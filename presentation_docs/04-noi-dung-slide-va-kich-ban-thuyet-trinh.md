# 04. Nội Dung 16 Slide (2 Module × 3 Phân Hệ) & Kịch Bản Thuyết Trình — Hackathon Ascend Tech

> **Đề tài:** **ACT-HKT 2026 (ACT PULSE)** — Hệ thống Chấm công & OKR nội bộ (Ascend Tech)
> **Cấu trúc chuẩn hệ thống:** **2 Module chính** (**Hệ thống Chấm công** & **Hệ thống OKR**) tổ chức xuyên suốt theo **3 Phân hệ Người dùng** (**Nhân viên** · **Quản lý** · **HR / Admin**) trên cùng một **Nền tảng dùng chung**.
> **Bộ Slide sẵn sàng trình chiếu & tải về:**
> - **HTML Trình chiếu có hiệu ứng & Zoom ảnh:** [`presentation_docs/slide-deck.html`](./slide-deck.html) *(16 slide 16:9, phím `F` toàn màn hình, `G` bật lời dẫn, click bất kỳ ảnh nào để phóng to)*
> - **PowerPoint chỉnh sửa được (`.pptx`):** [`presentation_docs/ACT-HKT-2026-Presentation.pptx`](./ACT-HKT-2026-Presentation.pptx) *(16 slide 16:9, hiệu ứng Fade, sơ đồ Mindmap native, ảnh app thật & Speaker Notes)*
> - **PDF 16:9 (`.pdf`):** [`presentation_docs/ACT-HKT-2026-Presentation.pdf`](./ACT-HKT-2026-Presentation.pdf)

---

## Bản Đồ Tổ Chức 16 Slide Khoa Học

| Phần | Slide | Trọng tâm trình bày | Hình ảnh / Trực quan đóng góp trực tiếp |
|---|---|---|---|
| **1. Vấn đề & Cấu trúc** | **01** | Trang Bìa — Hệ thống Chấm công & OKR nội bộ | Desktop *Cần làm* + Mobile *Chấm công* |
| | **02** | Ba bất cập thực tế tại Ascend Tech | *(3 thẻ vấn đề cô đọng sát thực trạng công ty)* |
| | **03** | **Bản đồ Mindmap Cấu trúc Hệ thống**: 2 Module × 3 Phân hệ & Nền tảng dùng chung | *(Sơ đồ Mindmap trực quan từ hub trung tâm tách 2 module × 3 phân hệ + thanh Nền tảng dùng chung)* |
| **2. Module 1: Hệ thống Chấm công** | **04** | **[Nhân viên]** Chấm công trực tiếp 5 lớp & AI Face (thay máy vân tay) | Màn *Chấm công 5 lớp* Desktop + Mobile + 5 thanh chạy tuần tự |
| | **05** | **[Nhân viên]** Đơn từ Auto-fill, Quỹ phép & Bảng công từng ngày | *Đơn của tôi* + *Bảng công cá nhân* |
| | **06** | **[Quản lý]** Duyệt đơn tập trung (SLA, Bulk Approve) & Lịch nhóm | *Duyệt đơn* + *Lịch nhóm* |
| | **07** | **[HR / Admin]** Tổng hợp Bảng công chuẩn tính lương & Quản lý Quỹ phép tự động | *Bảng công toàn công ty* + *Bảng phép toàn công ty* |
| **3. Module 2: Hệ thống OKR** | **08** | **[Nhân viên]** Thiết lập & Check-in OKR tập trung — bỏ hẳn Form rời & Excel | *Tổng quan OKR* (`/okr/dashboard`) + *OKR của tôi* (`/okr/my-okr`) |
| | **09** | **[Quản lý]** Duyệt OKR, Coaching 1-on-1 & Review OKR cả nhóm | *Review OKR cả nhóm* (sắp theo rủi ro) |
| | **10** | **[HR / Admin]** Quản trị Chu kỳ & Báo cáo tổng hợp OKR cho HR | *Trang Báo cáo OKR HR* (4 KPI, phân bố điểm, tra cứu & ghi chú HR, chốt chu kỳ, xuất Excel, OKR Cấp cao) |
| **4. Nền tảng Dùng chung** | **11** | **[Tự chủ Cấu hình]** HR chủ động cấu hình quy định — không còn phụ thuộc đối tác | Cặp đối chiếu *Bộ quy tắc vận hành* ↔ *Trang Nội quy NV* |
| | **12** | **[Thông báo & Kỹ thuật]** Thông báo đa kênh chống làm phiền · Kiến trúc gọn · Audit bất biến | *Nhật ký kiểm toán (`HTTP 405`)* + Mobile *Cần làm* |
| **5. Demo, Hạn chế & Kết** | **13** | **Live Demo** (3 phân hệ `136ACT` · `05ACT` · `01HR` trên cả 2 Module) | *(3 thẻ kịch bản demo rõ ràng)* |
| | **14** | **Ba điểm còn hạn chế hiện tại** (Chưa Offline/MDM · AI Liveness CPU · Chưa có Chat Bot thông minh & Chưa test/verify hết các luồng) | *(3 thẻ minh bạch, gọn gàng)* |
| | **15** | **Hiệu quả đem lại** — Ổn định vận hành · Chủ động cấu hình · Minh bạch toàn diện | *(3 cột giá trị theo 3 phân hệ + Đề xuất chạy song song 1–2 tuần)* |
| | **16** | **Cảm ơn & Q&A** *(Slide kết riêng biệt)* | *(Trang kết sang trọng với logo Ascend Tech & nút Q&A)* |

---

## Kịch Bản Lời Dẫn Ngắn Gọn Theo 5 Chặng (10–12 Phút Slide + 8–10 Phút Demo)

1. **Chặng 1 — Đặt vấn đề & Bản đồ Mindmap (Slide 01–03 · 2.5 phút):**
   - Nêu đúng 3 nút thắt tại công ty: (1) Máy vân tay không ăn/delay, kết nối phần cứng–phần mềm thiếu ổn định, quên chấm & quản lý miss đơn dẫn đến thiếu công cuối tháng; (2) Đổi rule phải nhờ đối tác/vận hành và thông báo chậm; (3) OKR qua Form/Excel/Chat rời rạc, thiếu phản hồi & báo kết quả tự động.
   - Mở **Slide 03 (Mindmap)** chỉ rõ bức tranh toàn cảnh: **2 Module chính (Chấm công & OKR)** tổ chức xuyên suốt theo **3 phân hệ người dùng (Nhân viên · Quản lý · HR/Admin)** và kết nối xuống **Nền tảng dùng chung**.
2. **Chặng 2 — Module 1: Hệ thống Chấm công (Slide 04–07 · 3 phút):**
   - Đi đúng thứ tự **Nhân viên** (Chấm công 5 lớp & AI Face thay vân tay → Đơn Auto-fill & Bảng công từng ngày hết thiếu công) → **Quản lý** (Duyệt hàng loạt chống miss đơn + Lịch nhóm) → **HR/Admin** (Tổng hợp Bảng công chuẩn tính lương, khóa kỳ, xuất Excel 1 click & Quản lý Quỹ phép tự động hoàn phép khi đổi lễ).
3. **Chặng 3 — Module 2: Hệ thống OKR (Slide 08–10 · 2.5 phút):**
   - Đi đúng thứ tự **Nhân viên** (Trang *Tổng quan OKR* nắm mục tiêu công ty + *OKR của tôi* thiết lập Form 4 Box, chép 1-chạm, Check-in minh chứng) → **Quản lý** (Coaching 1-on-1 & Review tập trung cả đội) → **HR/Admin** (Trang Báo cáo OKR đầy đủ 4 KPI, biểu đồ phân bố điểm, tra cứu chi tiết kèm ghi chú HR, chốt chu kỳ, xuất Excel & OKR Cấp cao trình BGĐ).
4. **Chặng 4 — Nền tảng dùng chung & Live Demo (Slide 11–13 · 2 phút + 8–10 phút Demo):**
   - Chỉ cặp ảnh **Slide 11** chứng minh HR tự cấu hình quy định không chờ đối tác và nhân viên thấy ngay trên *Nội quy*.
   - Chỉ **Slide 12** chốt hệ thống thông báo đa kênh (giờ yên lặng `21h–07h`, Digest `08h`) + kiến trúc chạy CPU thường + Audit Log bất biến `HTTP 405`.
   - Tại **Slide 13 (Live Demo)** mở 3 tab Chrome đăng nhập sẵn **`136ACT` → `05ACT` → `01HR`** (mật khẩu `123456`) để demo sống.
5. **Chặng 5 — Hạn chế, Hiệu quả & Cảm ơn Q&A (Slide 14–16 · 2 phút):**
   - Nói thẳng 3 điểm hạn chế (**Slide 14**): chưa chấm offline/MDM, AI Liveness CPU 3 frame, và chưa hỗ trợ Chat Bot thông minh cũng như chưa test & verify toàn bộ các luồng chạy ổn định trên thực tế.
   - Chốt hiệu quả thực tế cho đúng 3 phân hệ (**Slide 15**) + đề xuất chạy thử song song 1–2 tuần đối chiếu dữ liệu trước Go-Live.
   - Chuyển sang **Slide 16 (Cảm ơn & Q&A)** mời Ban Giám khảo đặt câu hỏi.

---

## 12 Câu Hỏi Q&A Trọng Tâm Từ Ban Giám Khảo

1. **Bỏ máy vân tay sang Web, mất mạng có chấm được không?** Chủ động tắt chấm công offline để tránh sai lệch giờ/tọa độ từ máy người dùng; khi mất mạng tạo đơn *Bổ sung công* có hạn mức & quản lý duyệt.
2. **AI nhận diện khuôn mặt dùng gì, có cần GPU không?** OpenCV **YuNet + SFace ONNX (128D)** chạy **100% CPU thường**, có Liveness 3 frame và bắt chấm công hộ 1:N (`PROXY_PUNCH_DETECTED`).
3. **Dữ liệu khuôn mặt có an toàn riêng tư không?** Đăng ký tháo khẩu trang & Consent → **HR duyệt 4 mắt** → **xóa sạch ảnh thô về `NULL`**, chỉ giữ vector 128D trên PostgreSQL `pgvector`; ảnh chấm công chỉ xử lý trên RAM.
4. **Có dùng AI chấm điểm OKR hay tính lương không?** **Không.** Toàn bộ nghiệp vụ công, phép, lương, OKR là Rule tất định minh bạch; AI chỉ trả % tương đồng khuôn mặt.
5. **HR sửa nhầm quy định trên Rule Engine thì sao?** Mỗi lần sửa tạo phiên bản mới có ngày hiệu lực & lý do; bấm **Rollback 1 chạm** để khôi phục bản trước ngay.
6. **File Excel bảng công có khớp file tính lương thật không?** Tự động tổng hợp công, phép, WFH theo đúng mẫu bảng công tính lương hiện hành của công ty (`Pine team_T10.2026`).
7. **Đổi ngày lễ trùng đơn nghỉ phép đã duyệt thì sao?** `LeaveHolidayReconciliationService` tự động hoàn lại ngày phép vào sổ cái và thông báo tới nhân viên.
8. **Trưởng nhóm không mang chức danh Manager duyệt đơn thế nào?** Phân quyền 2 trục: `managerScope` (từ cây tổ chức) cấp quyền duyệt đơn cho Trưởng nhóm (`138ACT`), còn ngày phép chức vụ chỉ gắn với `MANAGER`/`HR_MANAGER`.
9. **OKR lãnh đạo cấp cao không có sếp nội bộ xử lý thế nào?** Gom tại màn **OKR Cấp cao (`/okr/top-level`)** và xuất Excel nhiều sheet trình Ban Giám đốc.
10. **Thông báo nhiều có làm phiền ngoài giờ không?** Có khung **giờ yên lặng `21:00–07:00`**, hạn mức Push và gộp thành **1 email Digest lúc `08:00` sáng**.
11. **Nhân viên có cần cài app không?** **Không.** Web Responsive Mobile-First mở bằng Safari/Chrome, hỗ trợ Web Push OS & Passkey Face ID/Touch ID.
12. **Triển khai thực tế mất gì?** Đóng gói sẵn Docker Compose + `deploy-server.sh` (tự cấp HTTPS), chạy trên 1 server CPU thường; đề xuất chạy song song 1–2 tuần để kiểm thử & đối chiếu dữ liệu trước Go-Live.

---

## Cách Mở Trình Chiếu & Checklist 10 Phút Trước Giờ G

```bash
# Chạy từ thư mục gốc dự án (/Users/sang/Projects/App/act-hkt-2026)
python3 -m http.server 8899
# Mở: http://localhost:8899/presentation_docs/slide-deck.html
```
- [ ] Core (`:8080`), AI Face (`:8000/health`), Frontend (`:3000`) chạy xanh.
- [ ] Mở sẵn `slide-deck.html` (phím `F` toàn màn, `G` hiện lời dẫn) + bản dự phòng `ACT-HKT-2026-Presentation.pptx` / `.pdf`.
- [ ] Đăng nhập sẵn 3 cửa sổ Chrome: **`136ACT` · `05ACT` · `01HR`** (`123456`).
- [ ] Test webcam `/attendance/checkin`, phím tắt `Ctrl+K` và bật **Do Not Disturb** trên máy trình chiếu.
