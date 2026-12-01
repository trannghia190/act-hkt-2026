# ACT-HKT 2026 — Proposal & Kịch bản Thuyết trình

> **Hệ thống Quản lý Nhân sự nội bộ: Chấm công & Đơn từ · OKR & Đánh giá hiệu suất**
> Dùng cho: trình chiếu trước Ban giám khảo + HR + đại diện nhân viên.
> Định dạng: **15 phút thuyết trình + 10 phút demo sống** (có thể rút còn 5 phút nếu bị cắt).
> Ngày cập nhật: 30/11/2026 · Mọi số liệu trong tài liệu này đã được đối chiếu với
> hệ thống đang chạy (`localhost:8080`) và file gốc của công ty trong `doc/`.

---

## 0. Nguyên tắc chỉ đạo khi trình bày

Ba câu hỏi phải trả lời được sau mỗi phần, nếu không phần đó là "công nghệ cho vui":

| Câu hỏi | Vì sao quan trọng |
|---|---|
| **Ai đau?** | Người nghe phải thấy đây là *vấn đề của họ*, không phải bài toán kỹ thuật |
| **Giảm bao nhiêu thao tác?** | Tiêu chí đo của cả team: tiết kiệm bao nhiêu thao tác, bao nhiêu lần/tháng |
| **Có bám đúng quy trình đang chạy không?** | HR viết tài liệu yêu cầu bằng chính file Excel đang dùng hằng ngày |

> **Nguyên tắc trình bày:** nói về **người dùng trước, công nghệ sau**.
> Công nghệ chỉ được nhắc khi nó chứng minh được một lời hứa với người dùng.

> **Nguyên tắc viết tiêu đề slide — quan trọng không kém:**
> Tiêu đề phải là **thông điệp đang trình bày**, không phải **nhãn mô tả** và
> không phải **chỉ dẫn cho người nói**.
>
> | ❌ Tiêu đề kiểu guide | ✅ Tiêu đề kiểu thông điệp |
> |---|---|
> | "AI chỉ ở đúng 1 chỗ — và nói rõ giới hạn của nó" | "Chúng tôi **không** dùng AI để quyết định lương cho ai" |
> | "Quyết định 1: Mọi quy định đều cấu hình được" | "Công ty đổi quy định hôm nay — **nhân viên thấy ngay hôm nay**" |
> | "Chấm công 5 lớp" | "Bấm một lần — **5 lớp** tự kiểm tra, và biết ngay lớp nào chặn" |
>
> Quy tắc kiểm tra: đọc tiêu đề một mình, không cần nhìn slide — có hiểu được
> đang nói điều gì không? Nếu không, tiêu đề đó chưa xong.

---

## 1. Bố cục buổi trình chiếu (agenda đề xuất)

| # | Phần | Thời lượng | Slide | Demo |
|---|------|-------------|-------|------|
| 0 | Mở đầu — bài toán thật | 1 phút | 1–2 | — |
| 1 | Ba vai trò, ba nỗi đau + chấm công 1 chạm | 4 phút | 3–6 | — |
| 2 | Bốn quyết định thiết kế (điểm khác biệt) | 4 phút | 7–9 | — |
| 3 | Demo sống: 3 vai trò, 3 kịch bản | 10 phút | 10 | ✅ **trọng tâm** |
| 4 | Độ phủ nghiệp vụ & chất lượng giao diện | 3 phút | 11–12 | — |
| 5 | Kiến trúc & đã kiểm chứng | 2 phút | 13 | — |
| 6 | Giới hạn thành thật + roadmap | 2 phút | 14–15 | — |
| 7 | Kết + Q&A | 1 phút | 16 | — |

**Slide deck đã dựng sẵn:** `mockups/deck/index.html` — 16 slide 1440×810, dùng đúng
token design system của dự án, **có sẵn ảnh chụp app thật** (3 vai trò · 3 theme ·
4 khổ mobile) nên không cần chuẩn bị gì thêm.

```bash
cd mockups && python3 -m http.server 8899
# mở http://localhost:8899/deck/index.html
```

Phím tắt: `←/→` chuyển slide · `F` trình chiếu toàn màn · `G` bật/tắt **ghi chú
thuyết trình** (mỗi slide có sẵn lời dẫn) · nút **In / Xuất PDF** trên thanh công cụ.

> **Bật ghi chú thuyết trình (`G`) khi tập nói trước** — lời dẫn chi tiết của từng
> slide đã viết sẵn trong file này (mục §2) và trong deck.

---

### Slide 1 — Bìa (10 giây)

**Tiêu đề:** ACT-HKT 2026 — Quản lý Nhân sự nội bộ: Chấm công & OKR
**Phụ:** *Bám sát quy trình đang chạy. Không ai phải đổi cách làm việc.*

> **Lời dẫn:** "Hôm nay tôi không muốn trình bày về một phần mềm. Tôi muốn trình bày
> về **việc mỗi sáng nhân viên phải làm 4 thao tác chấm công, và mỗi cuối tháng HR
> phải gộp 37 bảng Excel bằng tay** — và bài toán là làm sao để nó biến mất."

---

### Slide 2 — Mỗi tháng công ty mất 160 thao tác chấm công và 2 ngày gộp bảng lương (1 phút)

**Nội dung:**

| Hiện trạng | Hậu quả |
|---|---|
| Chấm công qua bảng Excel / app không ràng buộc | Mất 4 thao tác/ngày × 2 lần × 20 ngày = **160 thao tác/tháng/người** |
| HR gộp bảng công tay từ 37 file Excel | **1–2 ngày** mỗi kỳ lương, sai số phát sinh ở ô tổng hợp |
| Quy định (quota đi muộn, hạn nộp đơn) nằm trong đầu HR | Mỗi người hỏi lại HR một lần → **hàng chục tin nhắn/tuần** |
| OKR ghi trên file, điểm chấm lệch nhau | Review cuối năm là **3–4 ngày** gộp file, không có lịch sử ai sửa gì |

**Điểm nhấn (nói to):** "Đây không phải đau điểm giả. Đây là những con số lấy từ chính
quy trình các anh/chị đang chạy — cùng file `Pine team_T10.2026_Timekeeping Report.xlsx`
mà HR dùng để tính lương tháng này."

> **Ghi chú cho người trình bày:** đừng nói "giảm 80% thao tác" ngay slide 1. Người nghe
> chưa tin hệ thống. Hãy để họ tự thấy con số ở slide 2–4 rồi mới tổng kết.

---

### Slide 3 — Anh Vũ chấm công 2 lần mỗi ngày — giờ còn 1 chạm (1 phút)

**Story:** *"Anh Vũ — 136ACT, kỹ sư phần mềm. Mỗi ngày anh làm đúng 3 việc: chấm công
vào, chấm công ra, và nhớ là mình còn 1 việc gì đó cần làm."*

| Việc | Trước | Sau (hệ thống này) |
|---|---|---|
| Chấm công | 4 chạm, lo lắng "có lọt không" | **1 chạm** + 5 lớp kiểm tra chạy song song, **< 4 giây** |
| Biết mình còn việc gì | nhớ trong đầu / hỏi lại sếp | Mở app → màn **"Cần làm"** gom đủ việc của cả Chấm công lẫn OKR |
| Biết còn bao nhiêu phép | vào menu → tìm số dư | Thẻ **"Tổng phép còn lại"** hiện ngay, tự cộng cả phép năm + phép tồn |
| Báo đi muộn | điền 5 field, tự tính phút, tìm ngày | **1 chạm** — hệ thống đọc log chấm công thật, điền sẵn ngày + số phút |
| Biết lương tháng này bao nhiêu | không có | **Bảng công của tôi** — chọn tháng, thấy ô nào sửa, khiếu nại 2 ngày |

**Điểm nhấn:** *"Cái quan trọng nhất không phải là nhanh hơn. Nó là **an tâm** — anh
chấm công xong biết chắc nó đã ghi đúng, không phải đi hỏi HR 3 ngày sau."*

---

### Slide 4 — Chị Tùng duyệt 12 đơn mỗi tuần — giờ còn 2 thao tác (1 phút)

**Story:** *"Chị Tùng — 05ACT, trưởng nhóm. Mỗi tuần chị phải duyệt 12 đơn, và 8/12 đơn
đó giống nhau đúng một kiểu."*

| Việc | Trước | Sau |
|---|---|---|
| Duyệt 12 đơn | 12 lần duyệt tay | **2 thao tác**: tick chọn nhiều → **Duyệt hàng loạt** (ghi 1 dòng audit cho cả lô) |
| Biết ai vắng hôm nay | hỏi từng người | **Lịch nhóm** — vắng / WFH / nghỉ phép của cả nhóm, cảnh báo xung đột |
| Biết đơn nào quá hạn | không có | Badge **quá hạn** ngay trên dòng đơn, tự đếm ngược |
| Tự duyệt đơn của mình (quản lý cấp cao) | đơn kẹt vô hình | Rule cho phép **tự duyệt** — có nhãn *"Đơn của tôi — tự duyệt"*, ghi log lý do |
| Xem điểm OKR cả nhóm | bảng Excel rời rạc | Bảng so sánh **3 nhóm điểm** (Business / People / TB), sắp theo rủi ro |

**Điểm nhấn:** *"Nhóm chị có 3 người thì nhanh. Nhóm 15 người thì 12 lần duyệt/tuần
là mất cả buổi sáng. Bulk approve là thứ giải quyết đúng chỗ đó."*

---

### Slide 5 — Chị Trang không còn gọi dev mỗi khi công ty đổi quy định (1 phút)

**Story:** *"Chị Trang — 01HR, HR Admin. Chị là người chịu điều chỉnh khi công ty đổi
quy định, và là người gộp bảng công ra file lương."*

| Việc | Trước | Sau |
|---|---|---|
| Đổi quota đi muộn / hạn nộp đơn / bán kính GPS / ngưỡng khuôn mặt | gọi dev sửa code, chờ deploy | **13 quy định trên 1 trang form** — đổi xong có ngày hiệu lực, có lịch sử phiên bản, **hoàn tác 1 chạm** |
| Sửa 1 ô sai trong bảng công | export → sửa Excel → import lại → dễ mất dữ liệu | **Bấm thẳng vào ô** → nhập ký hiệu mới, bắt buộc lý do, ô tô đỏ, giữ nguyên audit |
| Gộp bảng công ra file lương | làm tay từng bảng | **Export 1 click**, đúng **53 cột** khớp file `Pine team_T10.2026` — mở bằng Excel là chạy |
| Theo dõi ai sửa gì | không có | **Nhật ký kiểm toán append-only** — 2.199 dòng sẵn có, xóa là bị từ chối (HTTP 405) |
| Tra quy định khi nhân viên hỏi | google trong file pdf/docx | **Ctrl+K** — tra cứu tức thì, kèm ngày hiệu lực đang áp dụng |

**Điểm nhấn:** *"Điểm mấu chốt: **không có quy định nào hard-code**. Cùng một bộ quy tắc đó
điều khiển cả API, cả giao diện cho HR, và cả trang tra cứu cho nhân viên — không phải
3 bản ý tưởng riêng."*

---

### Slide 6 — Bấm một lần — 5 lớp tự kiểm tra, và biết ngay lớp nào chặn (1 phút)

**Nội dung — 5 lớp chạy song song, trả về từng lớp kết quả:**

| # | Lớp | Cơ chế | Nếu thiếu/sai |
|---|---|---|---|
| 1 | **Thiết bị** | Fingerprint trình duyệt + model/OS; tối đa **2 máy**, máy thứ 3 phải HR duyệt | Chặn + hướng dẫn thêm thiết bị |
| 2 | **Mạng nội bộ** | IP server nhìn thấy (không tin IP client gửi) + BSSID WiFi | Chặn (trừ ngày WFH đã duyệt) |
| 3 | **Vị trí** | Haversine, bán kính mặc định **150m** (cấu hình 50–5000m); sai số > 100m → chặn | Chặn |
| 4 | **Đúng ca** | Ca chuẩn + ca ngoại lệ theo nhóm/chức danh, có **thứ tự ưu tiên** | Chặn |
| 5 | **Khuôn mặt** | Camera trước + liveness + so khớp 1:1, ngưỡng 85% | Chặn, tối đa 3 lần/phiên |

**Điểm khác biệt so với hệ thống thật:** khi bị chặn, người dùng **biết chính xác
lớp nào chặn và cách khắc phục** — không phải "Chấm công thất bại".

> **Câu chốt:** "Chống gian lận không phải bằng cách chặn tất cả — mà bằng cách **chặn
> đúng lớp** và **nói rõ lý do**. Người không thể vượt 5 lớp cùng lúc; và khi bị chặn
> họ luôn biết phải làm gì tiếp."

---

### Slide 7 — Công ty đổi quy định hôm nay — nhân viên thấy ngay hôm nay (1 phút)

**Nội dung:**

* **13 quy định · 45 trường cấu hình** — chia 4 nhóm: Đơn từ · Chấm công & bảng công ·
  Nghỉ phép · Dùng chung & Thông báo.
* **Mỗi quy định có 1 form** sinh từ cùng một catalog → HR sửa → nhân viên đọc được
  ngay ở trang *"Nội quy & quy chế"* (câu thông báo điền sẵn giá trị đang áp dụng).
* **Versioning + rollback**: mỗi lần sửa tạo phiên bản mới, có lý do bắt buộc, có
  ngày hiệu lực, **hoàn tác 1 chạm**. (Hiện có bản v151, v152 trong bảng `rule_versions`.)
* **Không có "dry-run"** — thay bằng hộp thoại xác nhận: *thay đổi gì · ngày hiệu lực ·
  ai bị ảnh hưởng*. Rõ ràng hơn và nhanh hơn.

> **Câu chốt (nói đúng 1 lần, nhấn mạnh):** "Trong hệ thống này, **HR không phải gọi
> dev**. Mọi thứ công ty muốn siết — quota, hạn chót, luật phép tồn, bán kính chấm
> công, thang điểm OKR — đều là một ô trên form."

---

### Slide 8 — Chúng tôi KHÔNG dùng AI để quyết định lương cho ai (1 phút)

**Nội dung:**

* **Không dùng AI để ra quyết định nghiệp vụ.** Toàn bộ quota / phép / duyệt / điểm
  OKR / báo cáo đều là **rule** → tất định, truy vết được, giải thích được, chạy tức thì.
* **Ngoại lệ duy nhất: xác thực khuôn mặt khi chấm công.**
  * Mô hình **YuNet + SFace ONNX** (OpenCV) → vector 128D, lưu vào **pgvector**.
  * **Liveness** bằng chuyển động giữa 3 frame liên tiếp → chặn ảnh in / video.
  * So khớp **1:1** với hồ sơ của chính người đang đăng nhập, ngưỡng **85%** (HR cấu hình được).
  * **Chỉ lưu vector đặc trưng, không lưu ảnh thô.**
  * *(Diễn giải cho người không rành kỹ thuật: "camera nhìn thấy đúng người đang đăng
    nhập, và người đó phải **cử động** — ảnh in không qua được. Hệ thống trả về
    **một con số độ tương đồng**; ngưỡng do HR đặt; đạt hay không đạt là quyết định
    của rule, không phải của mô hình.")*
* **Kết quả cuối cùng vẫn là rule** (đạt / không đạt) — không suy đoán hành vi, không
  chấm điểm nhân sự.

> **Lời dẫn (rất quan trọng — đây là điểm gây tin tưởng nhất):**
> "Chúng tôi **cố tình không** dùng AI cho nghiệp vụ. Lý do: dữ liệu ở đây đi thẳng
> vào bảng lương và đánh giá nhân sự — một câu trả lời sai ở đây có hậu quả thật.
> Rule cho kết quả **tất định và luôn trả lời được** câu 'vì sao tôi bị chặn'.
> AI chỉ làm một việc duy nhất: **chứng minh người đứng trước camera là ai**."

---

### Slide 9 — File xuất ra mở là chạy trong phần mềm lương của công ty (1 phút)

**Nội dung — bảng đối chiếu "file gốc ↔ hệ thống":**

| Nguồn gốc của công ty | Hệ thống đã làm gì |
|---|---|
| `Pine team_T10.2026_Timekeeping Report.xlsx` (53 cột, ký hiệu R/AL/S/1.00) | Lưới bảng công **53 cột** (5 thông tin + 31 ngày + 17 tổng hợp), **17 cột tổng hợp tự tính** theo đúng công thức gốc (`AY=AM`, `AZ=SUM(...)`, `BA=SUM(...)`), export ra đúng cấu trúc đó |
| `Rule chấm công.xlsx` — sheet "Rule về chấm công" | 13 quy định mã hoá thành catalog có schema; sheet "Mẫu bảng chấm công" → lưới 53 cột; bảng tra ký hiệu 22 dòng → chú giải ký hiệu trong UI |
| `2026 OKR _ Guidance.pdf` + `OKR Form.csv` | Form **4 Box** (Box 1 hồ sơ · Box 2 Business · Box 3 People · Box 4 Self proposal), thang điểm **1–5 nguyên**, điểm TB tự tính, quy trình 5 bước, bảng tổng hợp HR **9 trường** |
| `06.2025_ACT Org chart` (PDF) | **21 nhóm lồng nhau** với trưởng nhóm, cấu quản lý suy ra từ cây nhóm — không có khái niệm "phòng ban" vì **file gốc cũng không có** |
| `OKR_doc.md` (quy trình 5 bước + 9 trường báo cáo) | Đúng thứ tự bước, đúng cửa sổ thời gian, đúng bảng tổng hợp |

> **Lời dẫn:** "Điểm chúng tôi muốn nhấn mạnh nhất cho HR: **chúng tôi không bịa thêm
> quy trình**. Không có 'phòng ban' vì file của công ty không có 'phòng ban'. Không có
> xếp loại A/B/C/D vì form gốc chấm điểm 1–5. Những gì chỉ có trong hệ thống chúng
> tôi mới đưa vào — và những gì đó đều là **tiện ích**, không phải **nghiệp vụ**."

---

### Slide 10 — Dẫn vào demo (15 giây)

**Nội dung:** 3 dòng, 3 ảnh thumbnail:
* Nhân viên (136ACT) — 1 chạm chấm công
* Quản lý (05ACT) — duyệt hàng loạt + lịch nhóm
* HR (01HR) — bảng công 53 cột + 13 quy định

> "Bây giờ em sẽ vào thẳng hệ thống đang chạy. Em đăng nhập 3 vai trò khác nhau,
> mỗi vai trò 1 kịch bản đúng painpoint vừa nói ở trên."

---

### Slide 11 — Hai bài toán HR giao — một hệ thống, một tài khoản, một nhật ký (1 phút)

**Nội dung — 3 cột:**

| Chấm công & đơn từ | OKR & đánh giá | Nền tảng dùng chung |
|---|---|---|
| Chấm công 1 chạm (5 lớp) | Form OKR 4 Box | Đăng nhập tài khoản nội bộ + OTP |
| Lịch công · Lịch nhóm | Check-in định kỳ | Màn **"Cần làm"** gom 2 module |
| 4 loại đơn từ (đi muộn · bổ sung công · nghỉ phép · WFH) | Review giữa năm + coaching | **Cmd+K** tra cứu toàn hệ thống |
| Quota + hạn nộp theo ngày | Đánh giá cuối năm (4 box) | Thông báo đa kênh (web · email · **push**) |
| 16 loại nghỉ **cấu hình được** | Duyệt OKR nhóm + trả lại kèm góp ý | Truyền thống duyệt đa cấp + SLA |
| Sổ phép + cộng phép tự động | Chu kỳ OKR cấu hình được | 13 quy định + versioning + rollback |
| Bảng công **53 cột** + sửa ô tại chỗ | Báo cáo HR 9 trường + export | Nhật ký kiểm toán append-only |
| Khiếu nại 2 ngày → chốt → khoá kỳ công | Điểm TB tự tính, **không xếp loại** | Cấu trúc nhóm lồng nhau linh hoạt |
| Xuất Excel đúng 53 cột | | 3 theme giao diện, mobile-first |

**Con số nói to:** *45 màn hình · 220 API endpoint · 40 bảng CSDL · 92 migration Flyway ·
13 quy định / 45 trường · 69 file kiểm thử (54 Python · 13 Node · 1 TS · 1 shell
+ 10 lớp JUnit) · 58 check nhất quán tài liệu — tất cả đều chạy xanh.*

---

### Slide 12 — Bảng 53 cột trên desktop, sang điện thoại là danh sách 2 dòng (1 phút)

**Nội dung:** 3 ảnh theme + 2 ảnh điện thoại, kèm các con số đo được:

| Điểm | Bằng chứng |
|---|---|
| **3 theme** đổi runtime | Ascend Clean (sáng) · Midnight Rail (rail tối) · Bento Studio (nền tối) — người dùng tự chọn trong hồ sơ |
| **Tương phản WCAG AA** | Đo tự động trên cả 3 theme (4.5:1 body · 3:1 chữ lớn) |
| **Responsive thật** | 7 bề rộng 320 / 360 / 390 / 414 / 768 / 1024 / 1440 — **không phần tử nào tràn ngang** |
| **Mobile là bố cục riêng** | Bảng nhiều cột trên desktop → **danh sách 2 dòng** trên điện thoại; bottom nav 5 mục |
| **Không emoji làm icon** | Toàn bộ SVG inline · tap target ≥ 32px |

> **Lời dẫn:** "Ba theme đổi ở runtime — kể cả ẩn trong hồ sơ cá nhân. Quan trọng hơn:
> **mobile KHÔNG phải bản thu nhỏ của desktop**, mà là bố cục riêng. Nhìn ảnh điện thoại:
> bảng 53 cột trên desktop, sang điện thoại là danh sách 2 dòng — không mất cột nào."

---

### Slide 13 — AI nằm ở service riêng — để business không phụ thuộc vào nó (45 giây)

**Nội dung — sơ đồ 5 khối:**

```
┌──────────────────────────────────────────────────────────┐
│  React 18 + TS + Tailwind  ·  3 theme  ·  responsive web  │
│  (không có app riêng — mở URL bằng điện thoại là chạy)   │
└───────────────┬──────────────────────────────────────────┘
                │  JWT (access 15' · refresh 7 ngày)
┌───────────────▼──────────────┐        ┌──────────────────┐
│  Core Service · Spring Boot  │───────▶│  AI Face Service │
│  3 module: attendance · okr  │◀───────│  FastAPI · OpenCV │
│  · auth · rule engine · OKR  │ 512D   │  YuNet + SFace    │
│  21 controller · 43 entity   │ vector │  liveness · pgvector│
└───────────────┬──────────────┘        └──────────────────┘
                │
   ┌────────────┴────────────┐
   ▼                         ▼
┌─────────────┐        ┌──────────────┐
│ PostgreSQL  │        │    Redis     │
│ 16 + pgvector│       │ cache · rate │
│ 40 bảng     │        │ limit login  │
└─────────────┘        └──────────────┘
```

**Ba quyết định kỹ thuật đáng nói:**
1. **Tách AI thành service riêng** — vì xác thực khuôn mặt là thứ duy nhất dùng
   mô hình; business không được phụ thuộc vào nó (ngoại lệ đúng 1 chỗ, đúng như cam kết).
2. **Vector lưu trong Postgres (pgvector)** — không phải file JSON. Nhân viên đăng ký
   ở máy này thì máy khác vẫn nhận diện được.
3. **Gia cố bảo mật (29/11):** HS512 thật cho cả Core↔AI, chặn IDOR đổi mật khẩu,
   OTP thật 6 số hết hạn 15', khóa tài khoản 5 lần sai → 10' → vĩnh viễn,
   CSP + security headers, Swagger tắt mặc định, `X-Internal-Token` bị Nginx strip.

---

### Slide 14 — Có 2 chỗ chưa xong — và chúng tôi nói trước thay vì để anh/chị tìm (1 phút) ← **ĐỪNG BỎ**

| Giai đoạn | Nội dung | Cam kết |
|---|---|---|
| **Đã chạy** | 2 module (Chấm công · OKR) + nền tảng dùng chung, 45 màn, 220 endpoint, 40 bảng, dữ liệu thật của công ty | Dùng thử nội bộ ngay |
| **P1 — 1 tháng** | Phân hệ CMS (thông báo · chính sách · biểu mẫu) · Offline queue · 3 theme hoàn thiện | Bổ sung phần bài toán HR còn thiếu |
| **P2 — 1 quý** | Đẩy thẳng ra **phiếu lương** (câu hỏi Mục 7 #1 của HR — hiện đã chốt là chỉ xuất bảng công, nhưng đường nâng cấp đã có) · Tích hợp phần mềm kế toán | |
| **P3 — 2 quý** | Chấm công offline bằng chữ ký số server · MDM/device binding phần cứng · Báo cáo phân tích theo xu hướng | |

---

### Slide 15 — 20 ngày đã có hệ thống chạy thật — phần còn lại là lộ trình (45 giây)

**Nội dung:**

| Giai đoạn | Nội dung | Cam kết |
|---|---|---|
| **Đã chạy** | 2 module (Chấm công · OKR) + nền tảng dùng chung, 45 màn, 220 endpoint, 40 bảng, dữ liệu thật của công ty | Dùng thử nội bộ ngay |
| **P1 — 1 tháng** | Phân hệ CMS (thông báo · chính sách · biểu mẫu) · Offline queue · 3 theme hoàn thiện | Bổ sung phần bài toán HR còn thiếu |
| **P2 — 1 quý** | Đẩy thẳng ra **phiếu lương** (câu hỏi Mục 7 #1 của HR — hiện đã chốt là chỉ xuất bảng công, nhưng đường nâng cấp đã có) · Tích hợp phần mềm kế toán | |
| **P3 — 2 quý** | Chấm công offline bằng chữ ký số server · MDM/device binding phần cứng · Báo cáo phân tích theo xu hướng | |

> **Điều kiện lên production:** 1 tuần chạy song song với Excel hiện tại, đối chiếu
> từng dòng trước khi chuyển hẳn.

---

### Slide 16 — Chúng tôi bỏ đi những bước mà công nghệ không cần thiết phải giữ (30 giây)

**Nội dung:**

> **"Chúng tôi không xây một phần mềm đẹp. Chúng tôi đã lấy đúng quy trình các anh/chị
> đang chạy bằng tay — và bỏ đi những bước mà công nghệ không cần thiết phải giữ.**
>
> **Nhân viên:** 1 chạm thay 4 chạm, và luôn biết mình còn việc gì.
> **Quản lý:** 12 lần duyệt thành 2 thao tác, và thấy rõ cả nhóm.
> **HR:** không còn gọi dev khi đổi quy định, không còn gộp bảng tay.
>
> **Bất biến của hệ thống: mọi quy định đều cấu hình được, mọi thao tác sửa dữ liệu
> công đều có dấu vết, và không một quyết định nào về lương hay nhân sự do AI quyết.**"

**CTA:** *"Em mời anh/chị đăng nhập thử bằng tài khoản demo: `136ACT` (nhân viên),
`05ACT` (quản lý), `01HR` (HR) — mật khẩu `123456`. Hoặc anh/chị đưa em vào dữ liệu
thật của nhóm mình, em dựng lại bảng công tháng này trong 1 buổi."*

---

## 3. Kịch bản demo chi tiết (10 phút)

> **Nguyên tắc demo:** luôn chạy **trước** khi trình bày (đừng demo "live" lần đầu).
> Chuẩn bị: 3 tab Chrome đã đăng nhập sẵn 3 vai trò, sẵn sàng bấm.

### Phụ lục A — Nhân viên (136ACT) — 3 phút

| Bước | Thao tác trên màn hình | Điểm cần nói (voice-over) | Mục tiêu chứng minh |
|---|---|---|---|
| A1 | Đăng nhập `136ACT` / `123456` → vào thẳng **"Cần làm"** | "Mở app là thấy ngay việc cần làm. Không phải menu 3 cấp." | Trang mặc định = việc cần làm |
| A2 | Chỉ vào tab P0/P1/P2 + badge đếm | "Phân 3 mức ưu tiên. Quá hạn ở trên cùng." | Gom việc chấm công **và** OKR vào 1 chỗ |
| A3 | Bấm **"Chấm công"** → camera bật → bấm nút **VÀO** | "1 chạm. Camera chạy 5 lớp kiểm tra song song." | < 4s, 1 chạm |
| A4 | Quan sát **khung 5 lớp** kết quả (thiết bị · mạng · GPS · ca · khuôn mặt) | "Từng lớp một. Không có 'chấm công thất bại' trơ trọi." | Minh bạch lớp chặn |
| A5 | Mở **"Bảng công của tôi"** → lịch tháng dạng ô vuông | "Chọn tháng, mặc định tháng này. Ô nào sửa thì tô đỏ." | Minh bạch dữ liệu công |
| A6 | Bấm 1 ô đã sửa → xem lý do + vòng lịch sử | "Ai sửa, sửa gì, lúc nào — tôi thấy luôn." | Minh bạch 2 chiều |
| A7 | Bấm **"Tạo đơn đi muộn"** → form **tự điền** ngày + số phút từ log thật | "Không phải tôi điền 5 field. Hệ thống đọc log chấm công rồi điền sẵn." | Prefill từ dữ liệu thật |
| A8 | Mở **"Số dư phép"** → thẻ **Tổng phép còn lại 13.5** | "13.5 = phép năm 8.5 + phép tồn 5.0. Tôi không phải tự cộng." | Không bắt người dùng tự tính |

### Phụ lục B — Quản lý (05ACT) — 3 phút

| Bước | Thao tác | Điểm cần nói | Mục tiêu chứng minh |
|---|---|---|---|
| B1 | Đăng nhập `05ACT` → **"Duyệt đơn"** | "Cùng một trang, nhưng gom đúng việc của chị." | 1 nguồn việc cho QL |
| B2 | Tick 3 đơn → bấm **"Duyệt N đơn đã chọn"** | "1 thao tác duyệt 3 đơn. Hệ thống ghi **1 dòng audit** cho cả lô." | Bulk + audit 1 dòng |
| B3 | Tab **Lịch nhóm** → lưới vắng/WFH/phép | "Chị biết ai vắng hôm nay mà không phải hỏi từng người." | Lịch nhóm 4 tầng phân quyền |
| B4 | **Duyệt OKR** → mở 1 hồ sơ → **2 nhóm Business / People** | "Đúng form 4 Box của file gốc. Không trọng số KR, không xếp loại A/B/C/D." | Bám form gốc |
| B5 | **Review OKR nhóm** → bảng điểm 3 nhóm | "So sánh được giữa các nhóm vì điểm luôn nguyên 1–5." | Điểm TB tự tính |

### Phụ lục C — HR (01HR) — 3 phút

| Bước | Thao tác | Điểm cần nói | Mục tiêu chứng minh |
|---|---|---|---|
| C1 | **Bảng công & chốt** → lưới **53 cột** | "53 cột: 5 thông tin + 31 ngày + 17 tổng hợp — **đúng file Pine**, không phải 45 cột." | Bám file thật |
| C2 | Vuốt ngang tới cột tổng hợp cuối | "17 cột này **tự tính** theo công thức gốc. HR không sửa tay." | Tính đúng công thức file |
| C3 | Bấm 1 ô → modal sửa → nhập ký hiệu mới + lý do → lưu | "Sửa tại chỗ. Bắt buộc lý do. Ô tô đỏ. Sau khi chốt kỳ là không sửa được nữa." | Sửa ô + audit + khoá |
| C4 | **Export Excel** → mở file | "Mở ra là đúng cấu trúc file lương công ty dùng." | Export khớp file thật |
| C5 | **Cấu hình quy định** → đổi 1 tham số (vd. số lần đi muộn) → lưu | "Không gọi dev. Có ngày hiệu lực, có lịch sử phiên bản, hoàn tác được." | Rule engine end-to-end |
| C6 | **Tra cứu nội quy** (Ctrl+K) → gõ "đi muộn" | "Câu trả lời cho nhân viên, điền sẵn giá trị đang áp dụng, có ngày hiệu lực." | 1 nguồn, 2 bên đọc |
| C7 | **Nhật ký kiểm toán** → lọc → bấm "Thử xoá" | "Nhật ký append-only — xoá là bị từ chối. 2.199 dòng thay đổi hiện đang lưu." | Bất biến kiểm toán |

> **Mẹo dự phòng:** nếu camera không hoạt động (không có webcam / ánh sáng xấu), **bỏ qua
> bước A3–A4 một cách tự nhiên** — nói "camera cần hồ sơ đăng ký trước, em sẽ quay
> lại phần này sau" và sang bước A5. Đừng debug trước mặt khán giả.

---

## 3b. Kịch bản demo **dự phòng** (khi không có camera / không có mạng)

Nếu bối cảnh trình chiếu không cho phép dùng camera thật, **đừng cố ép** — thay bằng
kịch bản này, vẫn chứng minh được đúng painpoint:

| Bước | Thao tác thay thế | Lời dẫn |
|---|---|---|
| A3' | Mở trang chấm công, bấm **"Chấm công"** → quan sát **khung 5 lớp hiện ra** (trạng thái camera lỗi vẫn hiển thị từng lớp) | "Ở đây em không quay được vì máy tính trình chiếu không có webcam — nhưng các anh/chị thấy **5 lớp này là 5 lớp thật**, không phải 5 ô màu. Khi có camera, em sẽ quay lại." |
| A4' | Mở **Nhật ký kiểm toán** → lọc "Chấm công" → xem dòng ghi từ lần chấm thật trước đó | "Đây là dấu vết của những lần chấm công thật của 136ACT — cùng dữ liệu em sẽ đưa vào bảng công." |
| A5'–A8 | Giữ nguyên (không cần camera) | |

> **Nguyên tắc:** thà **thừa nhận giới hạn của buổi trình chiếu** còn hơn **diễn
> một thứ không có thật**. Ban giám khảo tin những gì thừa nhận thiếu; họ không tin
> thứ được dựng sẵn.

---

## 4. Q&A dự phòng — 12 câu hỏi có thể bị hỏi

| # | Câu hỏi | Trả lời (ngắn, thẳng) |
|---|---|---|
| 1 | *"AI đặt ở đâu? Có dùng AI để chấm điểm OKR không?"* | **Không.** Toàn bộ nghiệp vụ là rule. AI chỉ ở xác thực khuôn mặt (YuNet + SFace), chỉ trả **điểm khớp**, ngưỡng do HR cấu hình, kết quả cuối vẫn là rule đạt/không đạt. Lý do: dữ liệu đi vào lương & đánh giá nhân sự — cần tất định & truy vết. |
| 2 | *"Chấm công hộ thì sao? Ai chấm giúp?"* | 3 lớp: (1) đối chiếu khuôn mặt 1:1 với **chính người đang đăng nhập** — A dùng camera của B là bị chặn; (2) thiết bị đã đăng ký, tối đa 2 máy, máy thứ 3 phải HR duyệt; (3) audit log ghi rõ. **Chúng tôi không hứa chặn được 100% gian lận** — chúng tôi hứa là 5 lớp độc lập cùng lúc và luôn có dấu vết. |
| 3 | *"Nhân viên mất mạng thì sao?"* | Hiện tại **chấm công offline đã bị bỏ có chủ ý**: dữ liệu client gửi lên không kiểm chứng được, ảnh hưởng thẳng bảng công — nên server từ chối rõ ràng và hướng nhân viên tạo đơn bổ sung công (có quota, có hạn). Nếu HR muốn bật lại offline, cần bổ sung logic đồng bộ ở backend trước — không phải bật một công tắc có sẵn. |
| 4 | *"Đổi quy định có phải gọi dev không?"* | **Không.** 13 quy định / 45 trường, có form, có versioning, có rollback 1 chạm. Lưu ý thẳng: phần CMS (thông báo/chính sách/biểu mẫu) là P1 — hiện đang phục vụ bằng trang "Nội quy & quy chế" sinh từ chính bộ quy định đó. |
| 5 | *"Bảng công có khớp file lương thật không?"* | **Đúng 53 cột**, đối chiếu từng cột với `doc/Pine team_T10.2026_Timekeeping Report.xlsx` bằng openpyxl (script kiểm tra tự động, không so tay). Ký hiệu gốc R/AL/S/1.00, 17 cột tổng hợp theo đúng công thức `AY=AM`, `AZ=SUM(AN,AO,AP,AQ,AS)`, `BA=SUM(AR,AT,AU,AV)`. |
| 6 | *"OKR có đúng form của công ty không?"* | Đúng `2026 OKR _ Guidance.pdf` + form CSV: 4 Box (Box 1 hồ sơ · Box 2 Business · Box 3 People · Box 4 Self proposal), thang **1–5 nguyên**, điểm TB tự tính, quy trình 5 bước, bảng tổng hợp HR 9 trường, export Excel. **Không xếp loại A/B/C/D** vì form gốc không có. |
| 7 | *"Có mở rộng cho chi nhánh/phòng ban khác không?"* | Có — cấu trúc **nhóm lồng nhau**, số tầng không fix cứng (công ty chỉ cần 2 tầng cũng được), quyền xem suy ra từ cây quản lý + thành viên nhóm. Nhưng hệ thống **không có khái niệm "phòng ban"/"chi nhánh"** vì file gốc của công ty không có — nếu HR cần thì thêm 1 bảng, không đụng nghiệp vụ đang chạy. |
| 8 | *"Dữ liệu lưu ở đâu? An toàn không?"* | PostgreSQL 16 + pgvector, 40 bảng, 92 migration Flyway, mọi thao tác sửa dữ liệu công/điểm đều ghi audit append-only. Bảo mật: bcrypt(12), JWT HS512 access 15' + refresh 7 ngày (xoay vòng, thu hồi khi đổi mật khẩu), OTP thật 6 số 15' tối đa 5 lần, khoá 5 lần sai → 10' → vĩnh viễn, chặn IDOR, HS512 cho lời gọi nội bộ Core↔AI, CSP + security headers, `X-Internal-Token` bị Nginx strip. |
| 9 | *"Nhân viên có phải cài app không?"* | **Không** — web responsive, mở bằng Safari/Chrome trên điện thoại là chạy, cùng URL với desktop. Không có PWA/app riêng, không lên App Store. |
| 10 | *"Chi phí vận hành? Cần hạ tầng gì?"* | Postgres + Redis + 2 backend + 1 frontend, Docker Compose sẵn (`hkt/deploy/docker/docker-compose.yml`), có manifest K8s. AI Face chạy CPU được — YuNet + SFace là model nhẹ, không cần GPU. |
| 11 | *"Còn thiếu gì?"* | Nói thẳng slide 14: CMS (P1), offline queue (P1), device binding phần cứng cần MDM, export trực tiếp ra phiếu lương (P2 — HR đã chốt hiện chỉ cần bảng công). |
| 12 | *"Bao giờ lên production?"* | Kỹ thuật đã chạy được local end-to-end. Lên production cần: đổi secret (`JWT_SECRET`, `INTERNAL_API_TOKEN` sinh ngẫu nhiên), cấu hình SMTP Gmail thật + VAPID key cố định, chạy migration trên DB thật, và 1 tuần chạy song song với Excel hiện tại để đối chiếu. |

---

## 5. Slide deck — 2 bản, chọn theo không gian trình bày

### 5a. Bản động — **khuyến nghị khi trình chiếu trực tiếp**

**`mockups/deck/live.html`** — 16 cảnh toàn màn, motion design thật:

| Hiệu ứng | Cảnh nào |
|---|---|
| **Số đếm tăng** (easing cubic) | Cảnh 2 — 160 thao tác, 2 ngày, 40+ tin nhắn, 4 ngày |
| **Dòng "trước → sau" hiện lần lượt** | Cảnh 3 (nhân viên), 5 (quản lý), 6 (HR) |
| **Demo 5 lớp xác thực chạy tuần tự** | Cảnh 4 — từng lớp chuyển xanh, lớp cuối hiện "✓ Khớp — ghi nhận công" |
| **13 quy định highlight lan toả** | Cảnh 7 — rule grid sáng dần theo thứ tự |
| **Timeline 20 ngày có chấm mốc** | Cảnh 15 — 11/11 → 30/11, điểm cuối xanh |
| **Ken Burns** (ảnh bìa chậm rội ra) | Cảnh 1 |
| **Nền gradient + lưới chạy chậm** | Cảnh 1, 7, 10, 16 |

Điều khiển: `←/→` chuyển cảnh · `G` ghi chú thuyết trình (panel trôi ở góc phải) ·
`F` toàn màn · chấm vào thanh dot để nhảy cảnh · đổi theme runtime trên thanh công cụ.

```bash
cd mockups && python3 -m http.server 8899
# http://localhost:8899/deck/live.html
```

### 5b. Bản tĩnh — dùng để xuất PDF hoặc gửi file

**`mockups/deck/index.html`** — 16 slide 1440×810.

* Toàn bộ ảnh trong cả 2 bản là **ảnh chụp trực tiếp từ hệ thống đang chạy**
  (`localhost:3000`) — 3 vai trò demo · 3 theme · 4 khổ mobile — không phải ảnh vẽ tay.
* Dùng đúng token design system của dự án (`docs/26`): đỏ Ascend, Inter +
  Plus Jakarta Sans + JetBrains Mono, bo góc 13–14px, chip 31px.
* Mỗi slide có **ghi chú thuyết trình** viết sẵn (bật/tắt bằng phím `G`).
* Nút chọn theme trên toolbar — đổi runtime, lưu localStorage.

```bash
cd mockups && python3 -m http.server 8899
# http://localhost:8899/deck/index.html
```

**Phương án B (nếu đối tác bắt buộc file .pptx):** xuất PDF từ **bản tĩnh** bằng nút
**In / Xuất PDF** (khung in đã đặt sẵn 1440×810 = khổ 16:9), rồi import vào
PowerPoint / Keynote. Mỗi slide giữ nguyên bố cục. Bản động không xuất PDF được —
nó dùng để trình chiếu trực tiếp.

**Phương án C (nếu cần thêm ảnh mới):** chụp lại bằng Playwright rồi nén webp:

```bash
cd hkt/frontend
cwebp -q 82 ảnh.png -o mockups/deck/img/w-<tên>.webp
```

---

## 6. Checklist trước giờ trình bày

- [ ] Backend chạy: `./run-local.sh` → `curl localhost:8080/api/v1/rules` trả 200
- [ ] AI Face service chạy (`localhost:8000/health`) — **bắt buộc** cho phần khuôn mặt
- [ ] Frontend chạy: `localhost:3000` trả 200
- [ ] 3 tab đã đăng nhập sẵn: `136ACT` · `05ACT` · `01HR`
- [ ] Chu kỳ OKR có dữ liệu: `psql -d pulse_db -f tests/restore_okr_demo_seed.sql`
      (bảng `okr_items` phải có 6 dòng — nếu 0 thì demo OKR sẽ trố)
- [ ] Camera test trước: mở trang chấm công, xác nhận camera bật và khung khuôn mặt hiện
- [ ] Export Excel: bấm thử 1 lần, mở file bằng Excel/Sheets xem đúng 53 cột
- [ ] Mở trước deck động: `http://localhost:8899/deck/live.html` — bấm `G` để bật ghi chú thuyết trình
- [ ] Mở sẵn 2 tab: `live.html` (trình chiếu) + `index.html` (dự phòng tĩnh)
- [ ] Mở trước 3 file: `mockups/redesign/index.html` (slide) · `doc/Pine team_T10.2026...xlsx`
      (đối chiếu khi bị hỏi) · `doc/2026 OKR _ Guidance.pdf` (đối chiếu form OKR)
- [ ] Bật `Cmd+K` trước khi lên sân khấu (biết phím tắt hoạt động)
- [ ] In sẵn 1 bản "câu hỏi dự phòng" (§4) để không bị hỏi lúng túng

---

## 7. Những câu KHÔNG được nói

| Không nói | Vì sao | Nói thay bằng |
|---|---|---|
| *"Hệ thống chấm công offline đầy đủ"* | Đã bỏ khỏi code | *"Hiện chống gian lận chặn offline có chủ ý; bật lại được bằng 1 rule"* |
| *"Đã đủ 3 phân hệ như tài liệu yêu cầu"* | Phân hệ CMS chưa có module riêng | *"2 phân hệ đã chạy; CMS là P1, nền versioning đã có sẵn để dựng lên"* |
| *"Chặn được 100% chấm công hộ"* | Không trung thực | *"5 lớp độc lập + audit; tôi không hứa chặn được hết, tôi hứa luôn có dấu vết"* |
| *"AI đánh giá hiệu suất nhân sự"* | Sai — đã quyết định bỏ | *"AI chỉ xác thực danh tính; điểm OKR là rule 1–5 nguyên"* |
| *"Bảng công 45 cột"* | Sai — file gốc là 53 | *"53 cột — đã đối chiếu bằng script với file gốc"* |
| *"Có xếp loại A/B/C/D"* | Đã bỏ, không có trong form gốc | *"Chỉ điểm 1–5 và điểm TB, không xếp loại"* |
| *"Tất cả đã xong 100%"* | Không đúng | *"2 module + nền tảng đã chạy; đây là những phần chưa xong"* |

---

## 8. Phụ lục — Bảng số liệu đã đối chiếu

| Con số | Giá trị | Nguồn kiểm chứng |
|---|---|---|
| Số màn hình | 45 | `mockups/index.html` (45 section `id="s…"`) |
| Màn hình redesign (HTML file) | 40 | `mockups/redesign/screens/*.html` |
| API endpoint | 220 | đếm `@*Mapping` trong core-service |
| Bảng CSDL | 40 | `information_schema.tables` (`pulse_db`) |
| Migration Flyway | 88 | `db/migration/*.sql` |
| Quy định | 19 | `GET /api/v1/rules` |
| Trường cấu hình của 13 quy định | 103 | `GET /api/v1/rules` → `currentValue` |
| Controller / Entity | 21 / 43 | đếm file trong core-service |
| Loại nghỉ phép | 16 (đều là loại hệ thống, HR thêm/sửa được) | `GET /api/v1/leave-types` + bảng `leave_types` |
| Nhóm tổ chức | 21 | `GET /api/v1/admin/teams/tree` |
| Người dùng seed | 73 | bảng `users` |
| Đơn từ seed | 307 | bảng `requests` |
| Nhật ký kiểm toán | 2.199 | bảng `audit_logs` |
| Thông báo | 6.981 | bảng `notifications` |
| Bút toán phép | 376 | bảng `leave_ledger` |
| Hồ sơ khuôn mặt | 7 (5 active) | bảng `face_profiles` |
| File kiểm thử | 69 | 54 Python · 13 Node · 1 TypeScript · 1 shell (+ 10 lớp JUnit) |
| Check nhất quán tài liệu | 58 | `scripts/check-consistency.sh` |
| Theme giao diện | 3 | `data-theme` trong `src/index.css` |
| Dòng code | ~65.300 | 29.173 Java + 36.115 TS/TSX |

> **Lưu ý:** các số này lấy từ hệ thống đang chạy ngày 30/11/2026. Trước khi trình bày,
> chạy lại `bash scripts/check-consistency.sh` và đếm lại nếu có thay đổi.
