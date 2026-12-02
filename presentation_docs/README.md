# Bộ Tài Liệu Chuẩn Bị Thuyết Trình — Hackathon Ascend Tech (ACT-HKT 2026)

> **Dự án:** **ACT PULSE / ACT-HKT 2026** — Hệ thống Quản trị Nhân sự Nội bộ Hợp nhất (**Chấm công & Đơn từ** · **OKR & Đánh giá Hiệu suất**)
> **Phiên bản mã nguồn đối chiếu:** Nhánh `main` (commit `21871ea`, cập nhật mới nhất)
> **Mục đích:** Bộ tài liệu tổng hợp toàn diện giúp nắm chắc 100% kiến trúc kỹ thuật, thuật toán AI nhận diện khuôn mặt, nghiệp vụ, các luồng thao tác UI và kịch bản thuyết trình trước Ban Giám khảo Hackathon **Công ty Cổ phần Công nghệ Ascend (Ascend Tech)**.

---

## 1. Danh Mục Tài Liệu Trong Thư Mục `presentation_docs/`

| STT | Tên File | Nội dung chính | Thời gian đọc gợi ý |
|---|---|---|---|
| **01** | [01-kien-truc-cong-nghe-va-ai-nhan-dien-khuon-mat.md](./01-kien-truc-cong-nghe-va-ai-nhan-dien-khuon-mat.md) | Cấu trúc mã nguồn monorepo, kiến trúc tổng thể, Tech Stack (Spring Boot 3 / React 18 / FastAPI / PostgreSQL `pgvector` / Redis / Docker / K8s), Bảo mật & **Chuyên sâu AI Nhận diện Khuôn mặt + Chấm công 5 lớp** | 15 phút |
| **02** | [02-tai-lieu-tinh-nang-va-nghiep-vu.md](./02-tai-lieu-tinh-nang-va-nghiep-vu.md) | Toàn bộ tính năng của 4 phân hệ nghiệp vụ, Mô hình phân quyền 2 trục độc lập, Bộ quy tắc 13 Rule, Sổ phép kế toán, Bảng công 53 cột, Vòng đời OKR 4 Box, Hệ thống thông báo đa kênh & 13 Cron Job tự động hóa | 15 phút |
| **03** | [03-14-flow-e2e-va-huong-dan-su-dung-ui.md](./03-14-flow-e2e-va-huong-dan-su-dung-ui.md) | **14 luồng End-to-End (E2E) trọng tâm** phủ kín Nhân viên · Quản lý · HR/Admin kèm hướng dẫn chi tiết từng bước bấm nút, tab, modal trên giao diện Frontend UI | 15 phút |
| **04** | [04-noi-dung-slide-va-kich-ban-thuyet-trinh.md](./04-noi-dung-slide-va-kich-ban-thuyet-trinh.md) | Bản đồ **16 Slide chuẩn (2 Module Chấm công & OKR × 3 Phân hệ Nhân viên · Quản lý · HR/Admin)**, kịch bản lời dẫn 5 chặng & 12 câu Q&A | 10 phút |
| **05** | [05-cau-truc-co-so-du-lieu-backend.md](./05-cau-truc-co-so-du-lieu-backend.md) | Toàn bộ **Cấu trúc Cơ sở dữ liệu BackEnd** (PostgreSQL 16 + `pgvector`): **39 bảng**, **498 cột**, **55 FK**, **94 Index**, 3 sơ đồ ERD Mermaid, ánh xạ 1:1 JPA `@Entity` & 92 Flyway Migrations (`V1` → `V92`) | 15 phút |
| **06** | [slide-deck.html](./slide-deck.html) | **Bản Slide HTML trình chiếu trực tiếp (16 Slide, 16:9)** — hiệu ứng mượt, click zoom ảnh, phím `G` hiện lời dẫn, nút tải `.pptx` & `.pdf` | Trình chiếu |
| **07** | [ACT-HKT-2026-Presentation.pptx](./ACT-HKT-2026-Presentation.pptx) | **File PowerPoint chỉnh sửa được (`.pptx`, 16 Slide 16:9)** — hiệu ứng chuyển slide Fade, ảnh app thật sắc nét & **Speaker Notes** từng slide | Tải & Sửa |
| **08** | [ACT-HKT-2026-Presentation.pdf](./ACT-HKT-2026-Presentation.pdf) | **File PDF trình chiếu 16:9 (16 trang)** xuất trực tiếp từ `slide-deck.html`, giữ nguyên 100% bố cục | Tải & Gửi |

---

## 2. Bảng Số Liệu Ghi Nhớ Nhanh ("Cheat Sheet" Lên Sân Khấu)

Mọi con số dưới đây đã được đối chiếu trực tiếp từ mã nguồn trên nhánh `main`:

| Hạng mục | Con số thực tế | Điểm nhấn khi nói với BGK |
|---|---|---|
| **Kiến trúc dịch vụ** | **2 Backend + 1 Frontend + 2 Data Store** | Core Service (Spring Boot 3 / Java 21) + AI Face Service tách biệt (Python FastAPI) + React 18 SPA + PostgreSQL 16 (`pgvector`) + Redis 7 |
| **Quy mô Backend** | **21 Controller · 223 API · 41 Entity · 92 Flyway Migrations** | Đầy đủ audit, versioning, 13 `@Scheduled` cron jobs tự động hóa |
| **Quy mô Giao diện** | **45 màn hình · 3 Theme runtime · Mobile bố cục riêng** | Ascend Clean · Midnight Rail · Bento Studio; bảng 53 cột tự chuyển danh sách 2 dòng trên điện thoại |
| **Bảng công chuẩn lương** | **53 cột** (5 TT + 31 ngày + 17 tổng hợp tự tính) | Khớp từng cột & công thức với file thật `Pine team_T10.2026_Timekeeping Report.xlsx` |
| **Bộ quy tắc động (Rule Engine)** | **13 quy định sạch** (0 config thừa sau V91–V92) | HR tự sửa trên form, có ngày hiệu lực, lịch sử phiên bản, **hoàn tác 1 chạm**, tự đồng bộ ra trang *Nội quy & quy chế* |
| **Chấm công chống gian lận** | **5 lớp chạy song song (< 4 giây)** | Thiết bị · Mạng nội bộ · GPS (150m) · Ca làm việc · Khuôn mặt AI (YuNet + SFace 128D + Liveness 3 frame) |
| **AI Nhận diện khuôn mặt** | **YuNet + SFace ONNX (128D) · Ngưỡng 85% · Chạy thuần CPU** | Không cần GPU; phát hiện khẩu trang lúc đăng ký; duyệt 4 mắt & **xóa sạch ảnh thô** sau khi duyệt; bắt chấm công hộ (`PROXY_PUNCH_DETECTED`) |
| **Quản lý Nghỉ phép** | **10 loại nghỉ hệ thống** (+ HR tự thêm) | Sổ cái kế toán append-only; tự động cộng phép ngày 15, thâm niên (+1đ/2 năm), chức vụ (+3đ); tự hoàn phép khi HR đổi lịch lễ |
| **OKR & Đánh giá** | **Form 4 Box · 3 Phase Dual-Window · Thang 1–5 nguyên** | Bám sát `2026 OKR _ Guidance.pdf`, không xếp loại A/B/C/D, có cổng **OKR Cấp cao** & Báo cáo HR **9 trường** |
| **Thông báo đa kênh** | **39 sự kiện · 3 kênh (Web · Email · Web Push)** | Giờ yên lặng `21:00–07:00`, hạn mức Push (3/ngày NV · 5/ngày QL), gộp bản tin sáng **08:00 Digest** |
| **Cơ cấu tổ chức** | **21 nhóm lồng nhau · Phân quyền 2 trục độc lập** | Bám đúng `06.2025_ACT Org chart`; tách rạch ròi vai trò chức danh (`role`) và phạm vi quản lý nhóm (`managerScope`) |
| **Kiểm thử tự động** | **12 JUnit · 55 API Test · 19 UI/Playwright · 9 Robot Suites** | Có thêm 6 test kiểm chứng xuất Excel 53 cột |

---

## 3. Tài Khoản Demo Chuẩn (Mật khẩu chung: `123456`)

| Tài khoản | Họ tên | Vai trò (`role`) | Phạm vi Quản lý (`managerScope`) | Mục đích demo |
|---|---|---|---|---|
| **`136ACT`** | VŨ VĂN LUẬN | `EMPLOYEE` | Không | **Demo Nhân viên:** Cần làm, Chấm công 5 lớp, Bảng công cá nhân, Đơn từ auto-fill, Số dư phép, My OKR |
| **`05ACT`** | NGUYỄN THANH TÙNG | `MANAGER` | Có (Trưởng nhóm) | **Demo Quản lý:** Duyệt đơn hàng loạt (Bulk Approve), Lịch nhóm, Duyệt OKR, Review OKR nhóm |
| **`01HR`** | Nguyễn Thị Thu Hà | `HR_MANAGER` | Có (Quản lý `05ACT`) | **Demo HR:** Bảng công 53 cột & Xuất Excel, Bộ quy tắc 13 Rule, Duyệt khuôn mặt, Audit Log append-only, Báo cáo OKR 9 trường |
| **`138ACT`** | Đỗ Minh Khôi | `EMPLOYEE` | Có (`leader_id` nhóm) | **Demo Phân quyền 2 trục:** Role `EMPLOYEE` nhưng vẫn có menu Quản lý để duyệt đơn nhóm (không nhận +3 ngày phép chức vụ) |
| **`137ACT`** | Lê Thị Quỳnh Anh (QA) | `EMPLOYEE` | Không | Tài khoản dự phòng có sẵn log thiếu check-out hôm qua để demo nút gợi ý tạo đơn bổ sung công |
| **`Admin`** | Quản Trị Viên Hệ Thống | `ADMIN` | Toàn quyền | Tài khoản quản trị tối cao hệ thống |

---

## 4. Lệnh Khởi Chạy Nhanh Để Ôn Tập & Trình Chiếu

### Chạy toàn bộ hệ thống Local (Backend Core + AI Face + Frontend)
```bash
./run-local.sh
# Frontend UI:      http://localhost:3000
# Core Service API: http://localhost:8080/api/v1
# AI Face Service:  http://localhost:8000/health
```

### Mở Slide Deck HTML trình chiếu trực tiếp (16 Slide — 2 Module × 3 Phân hệ)
```bash
# Chạy từ thư mục gốc dự án (act-hkt-2026)
python3 -m http.server 8899
# Bản chính 16 slide:      http://localhost:8899/presentation_docs/slide-deck.html
# Tải PowerPoint (.pptx):  http://localhost:8899/presentation_docs/ACT-HKT-2026-Presentation.pptx
# Tải PDF (.pdf):          http://localhost:8899/presentation_docs/ACT-HKT-2026-Presentation.pdf
```
- **Phím tắt điều khiển Slide Deck:** `←` / `→` chuyển slide · `F` toàn màn hình · `G` bật/tắt ghi chú lời dẫn · bấm **In / Xuất PDF** để xuất khổ 16:9.

### Khôi phục dữ liệu demo OKR trước giờ trình bày (nếu cần)
```bash
PGPASSWORD=postgres123 psql -h localhost -U postgres -d pulse_db -f tests/restore_okr_demo_seed.sql
```
