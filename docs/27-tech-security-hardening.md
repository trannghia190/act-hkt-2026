# 27 — Gia cố Bảo mật (Security Hardening) — Đợt 2026-11-29

> **Phạm vi:** Core Service (Spring Boot), AI Face Service (FastAPI), Frontend (React + Nginx), hạ tầng Docker Compose & script triển khai.
> **Tính chất:** Sửa lỗ hổng bảo mật (không thay đổi nghiệp vụ cốt lõi), có thay đổi hành vi ở luồng **đặt lại mật khẩu** và **đăng ký/đối chiếu khuôn mặt**.
> **Tài liệu liên quan:** [12-tech-auth-user-management.md](12-tech-auth-user-management.md), [21-tech-code-conventions.md](21-tech-code-conventions.md), [22-system-changelog-and-status-tracker.md](22-system-changelog-and-status-tracker.md).

---

## 1. Tóm tắt lỗ hổng & mức độ

| # | Lỗ hổng | Mức độ | Trạng thái |
|:--:|---|:--:|:--:|
| 1 | Đặt lại mật khẩu bằng OTP master `123456` + mật khẩu mặc định `Password@2026`, tự bật lại tài khoản LOCKED | 🔴 Critical | ✅ Đã sửa |
| 2 | AI Face Service chỉ **base64-decode** JWT mà không kiểm tra chữ ký → giả `role=ADMIN`, dò danh tính toàn bộ nhân viên | 🔴 Critical | ✅ Đã sửa |
| 3 | JWT secret hardcode mặc định trong `application.yml` và `docker-compose.yml` | 🔴 Critical | ✅ Đã sửa |
| 4 | Refresh token dùng thay được access token trong 7 ngày | 🟠 High | ✅ Đã sửa |
| 5 | CORS backend mở `*` kèm `allowCredentials` | 🟠 High | ✅ Đã sửa |
| 6 | IDOR đổi mật khẩu: user thường đổi được mật khẩu người khác qua `employeeCode` | 🟠 High | ✅ Đã sửa |
| 7 | `/auth/send-notification` cho phép user thường phát tán email | 🟠 High | ✅ Đã sửa |
| 8 | OTP dùng `Math.random`, không giới hạn số lần thử | 🟡 Medium | ✅ Đã sửa |
| 9 | Thiếu security headers/CSP; Swagger public; DB/Redis/API bind `0.0.0.0` | 🟡 Medium | ✅ Đã sửa |
| 10 | Bắt buộc đổi mật khẩu chỉ ở client, server không chặn | 🟡 Medium | ✅ Đã sửa |
| 11 | Token lưu `localStorage` | 🟡 Medium | ⚠️ Giảm thiểu bằng CSP, chưa chuyển HttpOnly cookie |

---

## 2. Chi tiết sửa đổi

### 2.1. Luồng đặt lại mật khẩu (OTP)

**Trước đây** (`AuthController` + `AuthServiceImpl`):
- Thiếu `otp` → mặc định `"123456"`; thiếu `newPassword` → mặc định `Password@2026`.
- So sánh OTP string thô, OTP sinh bằng `Math.random()`.
- Sau khi reset tự động `setStatus("ACTIVE")` → "hồi sinh" tài khoản đã khoá.
- Không giới hạn số lần thử.

**Hiện tại:**
- `POST /api/v1/auth/reset-password` **bắt buộc** đủ `email` (hoặc `employeeCode`), `otp`, `newPassword` (hỗ trợ alias `token`/`password`).
- OTP 6 chữ số sinh bằng `java.security.SecureRandom`, hiệu lực **15 phút**.
- Giới hạn **5 lần thử** (`MAX_OTP_ATTEMPTS`), khoá đếm theo `userId` để không lách bằng cách đổi giữa email và mã nhân viên.
- Trả lỗi **trung tính** ("Mã xác thực OTP không chính xác hoặc đã hết hạn") để tránh dò tài khoản.
- **Không** tự đổi trạng thái tài khoản; tài khoản `LOCKED`/`INACTIVE` bị từ chối reset.
- `sendPasswordResetOtp` im lặng nếu không tìm thấy user (không lộ tài khoản tồn tại).

> ⚠️ **Lưu ý kiến trúc:** `OTP_STORE` và `OTP_FAILED_ATTEMPTS` đang là `ConcurrentHashMap` **in-memory**. Nếu chạy nhiều instance Core sau load balancer, OTP phát ở instance A không dùng được ở instance B. Khi scale ngang cần chuyển sang Redis (đã có sẵn hạ tầng Redis).

### 2.2. Xác thực JWT

**Access vs Refresh token** (`JwtService`):
- Access token có claim `typ=access`; refresh token có `typ=refresh`.
- `JwtAuthenticationFilter` **chỉ chấp nhận** `typ=access` (token cũ không có `typ` vẫn được chấp nhận để tương thích phiên đang đăng nhập, nhưng refresh token luôn bị loại).
- Refresh token 7 ngày **không còn** dùng thay access token.

**JWT secret:**
- Bỏ secret hardcode trong `application.yml` và `docker-compose.yml`.
- `JwtService` đọc `${JWT_SECRET:}`; nếu rỗng, sinh khoá ngẫu nhiên tạm thời cho process (phiên mất khi restart) thay vì dùng secret ai cũng biết.
- HS512 yêu cầu tối thiểu **64 ký tự**.

**Bắt buộc đổi mật khẩu (server-side):**
- Token của phiên `mustChangePassword` mang `typ=FORCE_CHANGE_PASSWORD`.
- Filter chỉ cho phép gọi `/auth/**` (và health); mọi API nghiệp vụ khác trả **403** cho tới khi đổi mật khẩu.

### 2.3. Phân quyền & IDOR

- **Đổi mật khẩu** (`/auth/change-password`): chỉ `ADMIN`/`HR_ADMIN` được đổi hộ người khác (theo `employeeCode` gửi lên); user thường luôn đổi mật khẩu **của chính mình** — `employeeCode` từ client bị bỏ qua.
- **Gửi thông báo** (`/auth/send-notification`): yêu cầu role `ADMIN` hoặc `HR_ADMIN` trong `SecurityConfig`.

### 2.4. CORS

- Core: bỏ `"*"`, đặt `allowCredentials(false)`, whitelist header cụ thể (`Authorization`, `Content-Type`, `X-Auth-Token`, ...). Vì app xác thực bằng Bearer token (không cookie), tắt credentials là an toàn.
- AI: đọc `AI_ALLOWED_ORIGINS` (mặc định chỉ localhost), `allow_credentials=false`.

### 2.5. AI Face Service — xác thực thật

**Trước đây:** `extract_claims_from_token` chỉ base64-decode phần payload, không verify chữ ký → client tự chế token `{"role":"ADMIN"}` là qua.

**Hiện tại** (`app/main.py`):
- `verify_access_token(token)`: verify chữ ký **HS512** bằng `JWT_SECRET` (dùng chung với Core), kiểm tra `exp` và `typ=access`. Token rỗng/sai chữ ký/`alg=none`/hết hạn/refresh → `None`.
- `authorize_face_caller(authorization, x_internal_token)`:
  - `X-Internal-Token` khớp `INTERNAL_API_TOKEN` → caller nội bộ (Core).
  - Ngược lại cần `Authorization: Bearer <access token>` hợp lệ → lấy `ec`, `role`, `admin`.
  - Không có creds → **401**.
- `POST /api/v1/face/verify-json` và `POST /api/v1/face/enroll-json` (cả bản multipart) **bắt buộc** chứng thực.
- **Chống dò danh tính:** user thường chỉ đối chiếu với **chính mình** (AI tự ghi đè `expected_employee_code` bằng `ec` trong token). `ADMIN`/`HR_ADMIN` và Core được `1:N` để phát hiện chấm công hộ.
- Core gọi AI nội bộ qua `X-Internal-Token` (`FaceAiClient`, `AttendanceServiceImpl`).

### 2.6. Nginx & Frontend

- **Security headers** (`hkt/frontend/nginx.conf`): `X-Content-Type-Options`, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy`, `Permissions-Policy`, `Strict-Transport-Security`, và **CSP**:
  - `script-src 'self'` (không `unsafe-inline`).
  - `style-src` cho Google Fonts + inline style của React.
  - `img-src` cho `data:`, `blob:` (camera) và tile OpenStreetMap.
- **Chặn giả mạo token nội bộ:** location `/ai-face/` đặt `proxy_set_header X-Internal-Token "";` → client bên ngoài không thể gửi header này tới AI.
- **Theme bootstrap**: đoạn inline `<script>` trong `index.html` được tách ra file tĩnh `hkt/frontend/public/theme-init.js` để CSP siết `script-src` mà không cần `unsafe-inline`.
- **Swagger/OpenAPI tắt mặc định** (`springdoc.*.enabled=${OPENAPI_ENABLED:false}`).

### 2.7. Hạ tầng

- `docker-compose.yml`: `PUBLISH_HOST` mặc định **`127.0.0.1`** (Postgres, Redis, Core, AI không lộ ra ngoài); frontend vẫn publish theo `FRONTEND_PUBLISH`.
- Truyền `JWT_SECRET` và `INTERNAL_API_TOKEN` cho **cả** `core-service` và `ai-face-service` (phải trùng nhau).
- `deploy-server.sh`: sinh thêm `INTERNAL_API_TOKEN` ngẫu nhiên vào `.env`.
- `run-local.sh` / `start-dev.sh`: export bộ secret dev dùng chung cho Core và AI.

---

## 3. Biến môi trường & cấu hình

| Biến | Bắt buộc | Ý nghĩa | Giá trị dev |
|---|:--:|---|---|
| `JWT_SECRET` | ✅ (production) | Khoá HS512, ≥ 64 ký tự, **dùng chung Core + AI** | script dev tự export |
| `INTERNAL_API_TOKEN` | ✅ (production) | Token nội bộ Core → AI, **trùng ở hai service** | `dev-internal-token-please-change-me` |
| `AI_ALLOWED_ORIGINS` | ❌ | Whitelist CORS cho AI (mặc định localhost) | để trống |
| `OPENAPI_ENABLED` | ❌ | Bật Swagger/OpenAPI | `run-local.sh` bật `true` |

Sinh secret:
```bash
openssl rand -hex 32   # JWT_SECRET (64 ký tự hex)
openssl rand -hex 32   # INTERNAL_API_TOKEN
```

---

## 4. Hướng dẫn triển khai / nâng cấp

### 4.1. Triển khai mới
```bash
./deploy-server.sh
```
Script tự sinh `.env` (gồm `JWT_SECRET`, `INTERNAL_API_TOKEN`, mật khẩu DB) và chạy Compose.

### 4.2. Nâng cấp trên server đã có `.env`
1. **Bắt buộc:** đảm bảo `.env` có `JWT_SECRET` và `INTERNAL_API_TOKEN` (nếu thiếu, thêm vào; hai service sẽ cùng fallback default nếu cả hai đều thiếu, nhưng production nên đặt giá trị ngẫu nhiên).
2. **Rebuild frontend** (để copy `public/theme-init.js`) và **restart Core + AI**:
   ```bash
   cd hkt/deploy/docker
   docker compose --env-file .env -f docker-compose.yml build frontend core-service ai-face-service
   docker compose --env-file .env -f docker-compose.yml up -d
   ```
3. Kiểm tra nhanh:
   - `curl -sI https://<domain>/ | grep -i content-security-policy`
   - `POST /api/v1/auth/reset-password` thiếu OTP → phải bị từ chối.
   - Gọi `/ai-face/api/v1/face/verify-json` không có token → **401**.

### 4.3. Dev local
```bash
./start-dev.sh      # Docker: DB/Redis/Core/AI + Vite
# hoặc
./run-local.sh      # chạy Core/AI từ source
```
Cả hai đã export `JWT_SECRET`/`INTERNAL_API_TOKEN` dev.

> Lưu ý: chạy `docker compose up` **thủ công** mà không có `JWT_SECRET` thì AI sẽ fail-closed (verify trả 401) và Core dùng khoá tạm thời. Dùng script hoặc export biến trước.

---

## 5. Kiểm thử đã thực hiện

| Hạng mục | Lệnh | Kết quả |
|---|---|---|
| Backend test | `JAVA_HOME=<jdk21> mvn test` | ✅ 69 tests, 0 failures/errors |
| Backend compile | `mvn -DskipTests compile` (JDK21) | ✅ PASS |
| Frontend build | `npm run build` (`tsc && vite build`) | ✅ PASS |
| AI auth (unit) | 9 case: valid / sửa payload / `alg=none` / sai secret / refresh-as-access / hết hạn / 401 / internal / admin | ✅ PASS |
| Python syntax | `python3 -m py_compile app/main.py` | ✅ OK |
| Nginx config | `nginx -t` (Docker `nginx:alpine`) | ✅ OK |
| Compose | `docker compose config` / `ps` | ✅ OK |
| Frontend dist | kiểm tra `dist/index.html` | ✅ không còn inline script, có `theme-init.js` |

> **Chưa chạy:** full-stack E2E (dựng DB + migrate + đăng nhập thật + chấm công khuôn mặt). Cần chạy bổ sung trước khi release.

---

## 6. Rủi ro còn lại & khuyến nghị

1. **Token vẫn ở `localStorage`** — CSP chặt giảm thiểu XSS nhưng chưa đủ. Khuyến nghị chuyển refresh token sang **HttpOnly + Secure cookie** kèm CSRF token (thay đổi lớn ở cả Core và Frontend).
2. **Default DB password** `postgres123` vẫn là default của Compose cho dev; đã bind `127.0.0.1` nên không lộ internet. Production luôn dùng mật khẩu sinh ngẫu nhiên trong `.env`.
3. **OTP store in-memory** — cần Redis khi scale nhiều instance Core.
4. **`INTERNAL_API_TOKEN` default dev** (`act-pulse-internal-dev`) — an toàn ở production nhờ `.env` random, nginx strip header và AI bind localhost; vẫn nên đặt giá trị riêng.
5. **Tài khoản seed demo** — chưa xử lý trong đợt này.

---

## 7. Checklist vận hành

- [ ] `.env` production có `JWT_SECRET` (≥64 ký tự) và `INTERNAL_API_TOKEN` ngẫu nhiên.
- [ ] `INTERNAL_API_TOKEN` giống nhau ở Core và AI.
- [ ] Frontend đã rebuild (có `theme-init.js` trong image).
- [ ] Header `Content-Security-Policy` có trong response của trang chủ.
- [ ] `POST /ai-face/api/v1/face/verify-json` không token trả 401.
- [ ] Reset mật khẩu thiếu OTP bị từ chối; OTP sai quá 5 lần bị chặn.
- [ ] Swagger trả 404 (hoặc tắt) khi `OPENAPI_ENABLED` không đặt.
