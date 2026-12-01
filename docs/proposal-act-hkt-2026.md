# ACT-HKT 2026 — Proposal & Kịch bản Thuyết trình

> **Hệ thống Quản lý Nhân sự nội bộ: Chấm công & Đơn từ · OKR & Đánh giá hiệu suất**
> Dùng cho: trình chiếu trước Ban giám khảo + HR + đại diện nhân viên.
> Định dạng: **15 phút thuyết trình + 10 phút demo sống** (có thể rút còn 5 phút nếu bị cắt).
> Ngày cập nhật: 01/12/2026 · Mọi số liệu trong tài liệu này đã được đối chiếu với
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

| # | Phần | Thời lượng | Cảnh | Demo |
|---|------|-------------|-------|------|
| 0 | Mở đầu — bìa + bốn chu kỳ của một năm làm việc | 1:05 | 1–2 | — |
| 1 | Chuyện 1 · Anh Vũ · 08:02 — một ngày | 2:20 | 3 | — |
| 2 | Chuyện 2 · Chị Tùng · 17:40 — một tuần | 2:10 | 4 | — |
| 3 | Chuyện 3 · Chị Trang · 29/11 — một tháng | 2:20 | 5 | — |
| 4 | Chuyện 4 · Anh Hùng · T12 — một năm (OKR) | 2:15 | 6 | — |
| 5 | OKR — bốn lần bị thử | 1:50 | 7 | — |
| 6 | Phần còn lại — toàn cảnh đã dựng | 0:25 | 8 | — |
| 7 | Dưới nắp máy — kiến trúc & 3 quyết định | 1:15 | 9 | — |
| 8 | Demo sống: 3 vai trò, 3 câu chuyện vừa kể | 10:00 | 10 | ✅ **trọng tâm** |
| 9 | Kết + Q&A | 0:45 | 11 | — |

**Tổng phần nói ≈ 14:55.** OKR = cảnh 6–7 ≈ 4:05 (~27–30% thời lượng).

**Slide deck đã dựng sẵn:** `mockups/deck/index.html` — 11 slide 1440×810, dùng đúng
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

## 2. Kịch bản 11 cảnh — lời dẫn từng cảnh

> Mỗi cảnh dưới đây khớp 1-1 với `data-title` trong `mockups/deck/live.html` và
> với slide cùng thứ tự trong `mockups/deck/index.html`. Ghi chú thuyết trình trong
> deck chính là những lời dẫn này (bật/tắt bằng `G`).
>
> **Khung kể:** bốn câu chuyện (một ngày · một tuần · một tháng · một năm) → phần sâu
> nhất của năm (OKR) → phần rộng (toàn cảnh) → phần kỹ thuật → demo → kết.
> Ba điểm chưa làm được **không lên slide**, chỉ dùng trong Q&A — xem §4 và §7.

### Cảnh 1 — Bìa (15 giây)

**Tiêu đề:** Quản lý Nhân sự nội bộ: *Chấm công & OKR*
**Phụ đề:** Bốn câu chuyện — *một ngày, một tuần, một tháng, một năm* — và cách hệ thống trả lời từng câu chuyện.
**Chip:** ACT-HKT 2026 · 2 phân hệ + 1 nền tảng dùng chung · 39 entity · 223 API · 92 migration

> **Lời dẫn:** "Hôm nay tôi không trình bày một danh sách tính năng. Tôi kể **bốn câu
> chuyện** — một ngày, một tuần, một tháng, một năm làm việc — rồi cho anh/chị thấy hệ
> thống đã trả lời từng câu chuyện đó thế nào. Mọi ảnh trong buổi này đều chụp từ hệ
> thống đang chạy."

### Cảnh 2 — Bốn chu kỳ (50 giây)

**Tiêu đề:** Bốn chu kỳ — và *ba câu hỏi chung*

| Mốc | Nhân vật | Chu kỳ | Việc đang dở |
|---|---|---|---|
| 08:02 | Anh Vũ — nhân viên | một ngày | Xếp hàng máy vân tay, quên chấm công hôm trước |
| 17:40 | Chị Tùng — trưởng nhóm | một tuần | 14 đơn chờ duyệt, 12 đơn giống hệt nhau |
| 29/11 | Chị Trang — nhân sự | một tháng | 37 file Excel, quy định vừa đổi, bão về sớm |
| T12 | Anh Hùng — giám đốc | một năm | 6 file OKR, 3 cấp, 3 thang điểm khác nhau |

**Ba câu hỏi trả lời xuyên suốt:** việc này lặp lại bao nhiêu lần mỗi tháng? · mỗi lần
mất bao nhiêu thao tác? · ai đang phải gánh khi nó sai?

> **Lời dẫn:** "Đây là bốn người, bốn chu kỳ. Anh Vũ — một ngày: sáng ra đã phải xếp
> hàng chấm công. Chị Tùng — một tuần: thứ Sáu mở máy thấy mười bốn đơn chờ. Chị Trang —
> một tháng: chốt công với ba mươi bảy file Excel. Anh Hùng — một năm: gộp điểm OKR từ
> sáu file, ba cấp, ba thang điểm. Không ai trong bốn người làm sai nghiệp vụ. Họ chỉ
> đang bị công cụ bắt nhớ, bắt gộp tay, bắt chờ dev. Ba câu hỏi đi cùng cả bốn câu
> chuyện — và tôi sẽ trả lời ngay trong từng câu chuyện, không để đến cuối."

### Cảnh 3 — Anh Vũ · 08:02 · một ngày (2 phút 20)

**data-title:** `Một chạm, năm lớp`
**Tiêu đề:** 08:02 — một chạm, năm lớp, *không phải nhớ gì*

**Nỗi đau:** hàng 40 người trước máy vân tay; quẹt lần ba mới nhận vì tay ướt; thứ Sáu
quên chấm ra mà không biết còn kịp bổ sung không; bảng công tháng trước có ô sai đã quá
hạn khiếu nại; nhắn HR hỏi số phép, hai tiếng sau mới có trả lời.

**5 lớp kiểm tra chạy song song ngay sau một chạm:**

| # | Lớp | Kết quả |
|---|---|---|
| 01 | Thiết bị — điện thoại đã được HR duyệt | ✓ đã duyệt |
| 02 | Mạng — IP / BSSID nội bộ công ty | ✓ nội bộ |
| 03 | GPS — geofence bán kính 150 m | ✓ cách 12 m |
| 04 | Ca làm — 08:00–17:30, ca thường | ✓ trong ca |
| 05 | Khuôn mặt — AI liveness + chống chấm hộ | ✓ khớp |

**Trước → sau:** 4 thao tác → 1 chạm, dưới 4 giây. Hạn bổ sung, số phép, quy định mới —
hệ thống hiện sẵn trong "Cần làm"; anh Vũ không phải nhớ. Lớp nào chặn, màn hình nói rõ
lớp đó.

> **Lời dẫn:** "Tám giờ hai phút, thứ Hai. Anh Vũ đứng thứ ba trong hàng bốn mươi người
> trước máy vân tay. Quẹt lần một, máy báo đỏ — tay còn ướt vì trời mưa. Lần ba mới nhận.
> Vừa ngồi xuống, anh sực nhớ thứ Sáu tuần trước quên chấm ra — còn kịp bổ sung không?
> Ba ngày? Năm ngày? Không ai nói. Mở mail: bảng công tháng trước, một ô trống, đã quá
> hạn khiếu nại. Cách cũ bắt anh nhớ năm thứ cùng lúc: giờ vào, giờ ra, hạn bổ sung, số
> phép, quy định mới. Bây giờ quay lại tám giờ hai phút. Một chạm. Sau khi chạm, năm lớp
> kiểm tra chạy song song: thiết bị đã được HR duyệt; mạng nội bộ; GPS trong bán kính một
> trăm năm mươi mét; đúng ca; và khuôn mặt — microservice AI riêng chạy YuNet tìm khuôn
> mặt, SFace so khớp vector một trăm hai mươi tám chiều, kèm liveness chống chấm hộ. Lớp
> nào chặn, màn hình nói rõ lớp đó. Và quan trọng hơn tốc độ: anh Vũ không phải nhớ gì.
> Bốn thao tác còn một, dưới bốn giây. Nhưng một người chấm công đúng vẫn chưa đủ — thứ
> Sáu, người duyệt đơn là chị Tùng."

### Cảnh 4 — Chị Tùng · 17:40 · một tuần (2 phút 10)

**data-title:** `Mười hai đơn, một dòng audit`
**Tiêu đề:** 17:40 — mười hai đơn, một thao tác, *một dòng audit*

**Nỗi đau:** 14 đơn chờ, 12 đơn WFH giống hệt nhau (cùng ba ngày) — duyệt từng cái mất
25 phút; hai đơn quá hạn hai ngày không ai báo; thứ Hai ba người nghỉ cùng lúc mà lịch
họp đã gửi; đơn của chính chị kẹt vì sếp vắng.

**Bốn thay đổi — mỗi cái một con số:**

| Thay đổi | Cách làm mới | Số |
|---|---|---|
| 12 đơn giống nhau | Tick chọn cả lô, một nút duyệt — một bản ghi audit chứa danh sách đơn | 12 → 1 |
| Đơn quá hạn | Badge đếm ngược trên đầu danh sách, tự nhắc trước hạn 48 giờ | 0 im lặng |
| Lịch cả nhóm | Vắng · WFH · nghỉ phép trên một lưới, cảnh báo xung đột | 1 lưới |
| Đơn của chính mình | Đi tiếp người duyệt kế tiếp khi sếp vắng | không kẹt |

**Trước → sau:** 25′ → 3′ mỗi tuần. Đóng máy lúc 17:42 thay vì 18:20 — không đánh đổi
tốc độ lấy dấu vết (mở một dòng audit ra vẫn thấy từng đơn: ai duyệt, lúc nào, vì sao).

> **Lời dẫn:** "Mười bảy giờ bốn mươi, thứ Sáu. Chị Tùng mở máy: mười bốn đơn chờ duyệt.
> Mười hai đơn làm việc từ xa, cùng lý do, cùng ba ngày. Cách cũ bắt chị làm đúng mười
> hai lần: mở, đọc, bấm duyệt, đóng — hai mươi lăm phút. Hai đơn đã quá hạn hai ngày,
> không ai báo. Thứ Hai có ba người nghỉ cùng ngày, nhưng lịch họp đã gửi từ thứ Năm.
> Đơn của chính chị kẹt vì sếp vắng. Cùng mười hai đơn đó, bây giờ là một thao tác: tick
> chọn cả lô, một nút duyệt. Hệ thống ghi một dòng audit cho cả lô — mở ra vẫn thấy từng
> đơn: ai duyệt, lúc nào, vì sao. Đơn quá hạn có badge đếm ngược, tự nhắc trước bốn tám
> giờ. Lịch nhóm gom vắng, WFH, nghỉ phép vào một lưới. Đơn của chị đi tiếp tới người duyệt
> kế tiếp. Đây không phải giao diện gom nút: một lần duyệt lô sinh một bản ghi audit chứa
> danh sách đơn, mở rộng được ra từng đơn. Con số tôi muốn anh/chị nhớ: chị Tùng đóng máy
> lúc mười bảy giờ bốn hai. Và sai sót không dừng ở máy của chị — nó dồn xuống cuối tháng,
> lên bàn chị Trang."

### Cảnh 5 — Chị Trang · 29/11 · một tháng (2 phút 20)

**data-title:** `Sửa mà không mất dấu`
**Tiêu đề:** 29/11 — sửa được, và *vẫn truy được ai sửa*

**Nỗi đau:** chốt công tháng 11 bằng 37 file Excel từ 21 nhóm, gộp tay mất một ngày rưỡi;
sếp chốt giảm WFH từ 4 xuống 2 ngày — cách cũ phải gọi dev, chờ hai ngày deploy, trong
lúc chờ nhân viên vẫn xin 4 ngày; một ô công sai phải export → sửa Excel → import lại,
suýt mất ba dòng khác; chiều bão cả công ty về từ 15h, chị sửa tay cho 80 người; không
ai biết tuần trước ai đã sửa ô nào.

**Bốn việc — mỗi việc một con số:**

| Việc | Cách làm mới | Số |
|---|---|---|
| Đổi hạn mức WFH 4 → 2 ngày | Form quy định — có lý do, có phiên bản, hoàn tác được | 2 ngày → 30 giây |
| Sửa một ô công | Bấm thẳng vào ô, bắt buộc lý do — không export/import | 15 phút → 20 giây |
| Đặc cách một ngày (bão về sớm) | Thêm ngày lễ cả công ty, tự đối soát hồi tố sổ phép | 80 lượt → 1 |
| Chốt công tháng | Một lần export đúng 53 cột theo thứ tự file lương | 37 → 1 file |

**Dấu vết:** mọi thay đổi lưu *phiên bản · lý do · audit*; nhật ký append-only — mở một ô
là thấy ai sửa, lúc nào, vì sao.

> **Lời dẫn:** "Chị Trang chốt công tháng Mười Một: ba mươi bảy file Excel từ hai mươi mốt
> nhóm, gộp tay mất một ngày rưỡi. Sáng hôm đó sếp chốt giảm WFH từ bốn ngày xuống hai.
> Cách cũ: gọi dev, chờ hai ngày deploy — trong lúc chờ, nhân viên vẫn xin bốn ngày theo
> quy định cũ. Một bạn báo ô công sai; chị export, mở Excel, sửa, import lại — suýt mất
> thêm ba dòng khác. Chiều bão, sếp cho cả công ty về từ mười lăm giờ; chị sửa tay cho
> tám mươi người. Khi sếp hỏi 'ô này ai sửa?', chị không có câu trả lời. Bây giờ, cùng
> ngày 29 tháng 11. Quy định nằm trên form quy định: đổi hạn mức WFH từ bốn xuống hai —
> ba mươi giây, bắt buộc lý do, lưu phiên bản mới, hoàn tác được. Sửa một ô công: bấm
> thẳng vào ô, ghi lý do — hai mươi giây thay vì mười lăm phút, không mất dòng nào.
> Đặc cách một ngày: thêm ngày lễ cả công ty, tự đối soát hồi tố sổ phép — một thao tác
> thay vì tám mươi lượt sửa tay. Chốt công: một lần export, đúng năm mươi ba cột. Và mọi
> thay đổi đều có dấu vết: nhật ký append-only, không có chức năng xoá, repository không
> cho sửa bản ghi cũ. Cái thay đổi lớn nhất không phải nhanh hơn — là khi sếp hỏi 'ô này
> ai sửa', chị Trang có câu trả lời trong ba giây. Nhưng còn một câu hỏi lớn hơn: cả năm
> nay, công ty đã đi được đến đâu? Câu hỏi đó thuộc về anh Hùng."

### Cảnh 6 — Anh Hùng · T12 · một năm (2 phút 15)

**data-title:** `Sáu file, một cây`
**Tiêu đề:** Tháng 12 — sáu file, *một cây mục tiêu*

**Nỗi đau:** OKR năm nằm trong 6 file Excel, 3 cấp, mỗi cấp chấm một kiểu (1–5, 1–10, %);
gộp ba ngày vẫn không chắc số nào đúng; không biết ai sửa điểm của ai; không có đường nối
từ mục tiêu công ty xuống từng nhân viên.

**Ba vòng của một chu kỳ OKR:**

| Vòng | Ai | Việc |
|---|---|---|
| 1 · đầu năm | Nhân viên khai | 4 Box · chép mục tiêu của sếp · check-in, tiến độ tự tính · tự chấm 1–5 |
| 2 · giữa & cuối năm | Quản lý chấm | Duyệt/trả lại kèm góp ý · review cả nhóm 1 bảng · sửa điểm bắt buộc lý do |
| 3 · sau khi chốt | HR tổng hợp | Ai chưa nộp · phân bố điểm · chốt & khoá kỳ · bảng 9 trường + export |

**Trước → sau:** 6 → 1 (file Excel → một cây quản lý) · 3 → 1 (thang điểm → một thang
chung) · 3–4 ngày → 1 (bảng 9 trường, sắp theo rủi ro). *Một nguồn số* — số nào cũng truy
ngược được về mục tiêu công ty và về người đã sửa.

> **Lời dẫn:** "Tháng Mười Hai. Anh Hùng, giám đốc, cần một con số để trả lời ban điều
> hành: năm nay công ty đạt bao nhiêu phần trăm mục tiêu? Con số đó đang nằm trong sáu
> file Excel, ba cấp. Ban giám đốc chấm một đến năm. Phòng chấm một đến mười. Nhóm chấm
> phần trăm. Anh Hùng và trợ lý gộp ba ngày, vẫn không chắc số nào đúng. OKR trong hệ thống
> không phải form nộp cuối năm — nó là một vòng lặp có hạn, ba vòng. Vòng một, đầu năm:
> nhân viên khai form bốn box, chép một chạm mục tiêu của sếp, check-in định kỳ, tiến độ
> tự tính, tự chấm một đến năm. Vòng hai, giữa và cuối năm: quản lý duyệt hoặc trả lại
> kèm góp ý; review cả nhóm trên một bảng; sửa điểm bắt buộc lý do. Vòng ba, sau khi chốt:
> HR theo dõi ai chưa nộp, xem phân bố điểm, chốt và khoá kỳ, xuất bảng chín trường. Sáu
> file biến thành một cây quản lý. Ba thang điểm biến thành một thang chung. Gộp ba bốn
> ngày biến thành một bảng — số nào cũng truy ngược được. Điều anh Hùng muốn không phải
> thêm báo cáo — là một con số anh dám mang ra họp hội đồng. Nhưng một năm không phải
> đường thẳng. Có bốn lần hệ thống bị thử."

### Cảnh 7 — Bốn lần bị thử (1 phút 50)

**data-title:** `Bốn lần bị thử`
**Tiêu đề:** Bốn lần bị thử — xử lý *bằng luật, không bằng ghi chú tay*

| # | Tình huống | Cách hệ thống xử lý |
|---|---|---|
| 01 | Chuyển phòng giữa năm | Reviewer cũ giữ nguyên; tái phân công có lý do, có audit — không mất lịch sử |
| 02 | Vào giữa năm | Mục tiêu tự scale theo số ngày còn lại, có cờ "điều chỉnh cho nhân viên mới" |
| 03 | Nghỉ việc giữa kỳ | Ẩn khỏi báo cáo điểm nhưng giữ nguyên lịch sử |
| 04 | Quản lý cấp cao | OKR ban điều hành đánh giá ngoài hệ thống — tránh xung đột lợi ích |

**Bảng tổng hợp HR 9 trường:** mã NV · họ tên · phòng · quản lý · điểm Business · điểm
People · trung bình · xếp loại · trạng thái — xuất Excel đúng thứ tự.

> **Lời dẫn:** "Bốn lần bị thử — và cả bốn đều là chỗ file Excel vỡ. Một: nhân viên
> chuyển phòng giữa năm — reviewer cũ giữ nguyên, tái phân công có lý do, có audit. Hai:
> vào giữa năm — mục tiêu tự scale theo số ngày còn lại, có cờ 'điều chỉnh cho nhân viên
> mới'. Ba: nghỉ việc giữa kỳ — ẩn khỏi báo cáo điểm nhưng giữ nguyên lịch sử. Bốn: quản
> lý cấp cao — OKR ban điều hành đánh giá ngoài hệ thống, tránh xung đột lợi ích. Cả bốn
> xử lý bằng luật và dữ liệu, không bằng ghi chú tay và mail. Bảng tổng hợp chín trường
> xuất Excel đúng thứ tự. Đó là phần sâu nhất của OKR. Còn phần rộng của cả hệ thống —
> tôi để một cảnh."

### Cảnh 8 — Phần còn lại (25 giây)

**data-title:** `Phần còn lại`
**Tiêu đề:** Phần còn lại — *đã dựng, không phải bản vẽ*

Lưới 10 ảnh chụp thật: Cần làm · Đơn từ đa loại · Nghỉ phép & số dư · Bảng công của tôi ·
Lịch nhóm · Quy định & phiên bản · Ca & lịch làm việc · Bảng nghỉ toàn công ty · Cây tổ
chức · Tra cứu Ctrl+K.

> **Lời dẫn:** "Ngoài bốn câu chuyện này, hệ thống đã dựng xong phần còn lại: đơn từ đa
> loại, nghỉ phép và số dư, bảng công cá nhân, lịch nhóm, quy định, ca làm, cây tổ chức,
> tra cứu toàn văn. Mỗi màn thay một việc đang làm tay. Không phải bản vẽ, không phải màn
> hình giả — demo sẽ đi qua."

### Cảnh 9 — Dưới nắp máy (1 phút 15)

**data-title:** `Dưới nắp máy`
**Tiêu đề:** Dưới nắp máy — *mỗi quyết định trả lời một lời hứa*

**Số liệu nền:** 28.2k dòng Java (176 file) · 36.8k dòng TS/TSX (108 file) · 223 API
endpoint · 92 migration · 39 entity.

**Kiến trúc:** Frontend (React 18 · TypeScript 5.6 · Vite 5 · Tailwind 3.4 — 39 route ·
3 theme · 156 token) → **core-service** (Spring Boot 3.3.4 · Java 21 — modular monolith, 4
package: attendance · auth · notification · okr; 21 controller · 223 endpoint) + **ai-face-service**
(Python 3.11 · FastAPI · YuNet + SFace ONNX · liveness) ⇄ PostgreSQL 16 (pgvector) · Redis 7.

**Ba quyết định — mỗi cái trả lời một lời hứa đã kể:**

| Quyết định | Trả lời lời hứa của | Nội dung |
|---|---|---|
| Rule engine có phiên bản | chị Trang | 19 rule seed, 13 đang chạy; thay đổi lưu `rule_versions`, có lý do và hoàn tác |
| 5 lớp xác thực song song | anh Vũ | Thiết bị · mạng · GPS 150 m · ca · khuôn mặt; mỗi lớp trả kết quả độc lập |
| Notification engine | chị Tùng | 45 event × 3 kênh; quét 30 phút; quiet hours 21–07, dedupe 12 h, tối đa 3 push/ngày |

> **Lời dẫn:** "Đằng sau bốn câu chuyện là ba quyết định kỹ thuật — mỗi quyết định trả
> lời đúng một lời hứa tôi đã nói. Một: rule engine cấu hình-hoá có phiên bản — mười chín
> rule seed, mười ba rule đang chạy, mọi thay đổi lưu vào rule_versions, có lý do và hoàn
> tác. Đây làm nên câu 'đổi quy định không cần gọi dev' của chị Trang. Hai: năm lớp xác
> thực song song với microservice AI riêng — cái làm nên 'một chạm, không phải nhớ' của
> anh Vũ. Ba: notification engine — bốn mươi lăm sự kiện, ba kênh, quét mỗi ba mươi phút,
> quiet hours ban đêm, dedupe mười hai giờ, tối đa ba push mỗi ngày — cái làm nên 'mười
> hai thông báo gộp còn một', để hệ thống không chết vì bị tắt thông báo. Kiến trúc:
> modular monolith — một Spring Boot service chia bốn package nghiệp vụ, cộng một
> microservice AI tách riêng vì tải và vòng đời khác. Java hai mốt, Spring Boot ba chấm
> ba, PostgreSQL mười sáu có pgvector, Redis bảy; frontend React mười tám, TypeScript,
> Vite, Tailwind."

### Cảnh 10 — Dẫn vào demo (30 giây)

**data-title:** `Dẫn vào demo`
**Tiêu đề:** Ba vai trò, *ba câu chuyện vừa kể*

| Tab | Vai trò | 3 việc sẽ thao tác |
|---|---|---|
| 01 · 08:02 | Nhân viên · 3 phút | Chấm công 1 chạm (xem 5 lớp) · mở "Cần làm", gửi đơn bổ sung công · xem phép, tra cứu Ctrl+K |
| 02 · 17:40 | Quản lý · 3 phút | Duyệt hàng loạt 12 đơn · xem lịch nhóm, cảnh báo xung đột · review OKR cả nhóm trên 1 bảng |
| 03 · 29/11 | Nhân sự · 4 phút | Đổi hạn mức WFH trên form quy định · sửa 1 ô bảng công — xem audit · export 53 cột, chốt & khoá kỳ |

> **Lời dẫn:** "Ba câu chuyện vừa kể, giờ là ba vai trò trên hệ thống thật. Ba tab đã
> đăng nhập sẵn. Nhân viên: chấm công một chạm, xem năm lớp chạy, mở 'Cần làm'. Quản lý:
> duyệt lô mười hai đơn, xem lịch nhóm, review OKR cả nhóm. Nhân sự: đổi quy định, sửa
> một ô công, xem audit, export năm mươi ba cột. Mọi thao tác trên dữ liệu thật — không
> phải bản mô phỏng."

### Cảnh 11 — Kết (45 giây)

**data-title:** `Kết`
**Tiêu đề:** Bốn chu kỳ. *Một hệ thống trả lời cả bốn.*

| Trước → sau | Việc |
|---|---|
| 4 → 1 | Thao tác chấm công (một chạm, dưới 4 giây) |
| 25′ → 3′ | Duyệt đơn mỗi tuần |
| 15′ → 20″ | Sửa một ô bảng công |
| 37 → 1 | File Excel chốt công |

> **Lời dẫn:** "Bốn chu kỳ, bốn con số. Nhưng điều tôi muốn để lại là: không ai phải đổi
> cách làm việc. Hệ thống đến với quy trình đang chạy, không bắt quy trình chạy theo hệ
> thống. Và nếu anh/chị hỏi vì sao không phải Excel hay một SaaS có sẵn — vì năm mươi ba
> cột lương, mười sáu loại nghỉ, và một cây OKR ba cấp là những thứ chỉ đúng khi làm riêng
> cho quy trình này. Cảm ơn anh/chị — tôi sẵn sàng nhận câu hỏi."

**Ghi chú:** ba điểm chưa làm được (đặc cách ca/giờ một ngày · ngày hiệu lực quy định áp
dụng hồi tố · kênh SMS/Zalo) **không lên slide**, chỉ dùng khi Q&A — xem §4 và §7.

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

### Phụ lục C — HR (01HR) — 4 phút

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

## 4. Q&A dự phòng — 15 câu hỏi có thể bị hỏi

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
| 11 | *"Còn thiếu gì?"* | Trả lời theo bộ Q&A dự phòng (không lên slide): CMS (P1), offline queue (P1), device binding phần cứng cần MDM, export trực tiếp ra phiếu lương (P2 — HR đã chốt hiện chỉ cần bảng công). |
| 12 | *"Bao giờ lên production?"* | Kỹ thuật đã chạy được local end-to-end. Lên production cần: đổi secret (`JWT_SECRET`, `INTERNAL_API_TOKEN` sinh ngẫu nhiên), cấu hình SMTP Gmail thật + VAPID key cố định, chạy migration trên DB thật, và 1 tuần chạy song song với Excel hiện tại để đối chiếu. |
| 13 | *"Cả công ty về 15h do bão thì sao? Có ca/giờ đặc biệt một ngày không?"* | Hiện có: thêm ngày lễ cả công ty + tự đối soát hồi tố sổ phép, và sửa hàng loạt ký hiệu một ngày. **Chưa có ca/giờ đặc biệt cho riêng một ngày** — đã nằm trong roadmap, không giấu. |
| 14 | *"Đổi quota có áp từ ngày hiệu lực không?"* | Có lưu và hiển thị ngày hiệu lực; **hiện áp dụng ngay khi lưu, chưa hồi tố**. Version + rollback + lý do thì có thật. |
| 15 | *"Nhắc qua Zalo/SMS không?"* | **Chưa.** Đang có in-app, email digest 08:00, web push (VAPID). |

---

## 5. Slide deck — 2 bản, chọn theo không gian trình bày

### 5a. Bản động — **khuyến nghị khi trình chiếu trực tiếp**

**`mockups/deck/live.html`** — 11 cảnh toàn màn, motion design thật:

| Hiệu ứng | Cảnh nào |
|---|---|
| **Số đếm tăng** (easing cubic) | Cảnh 11 — 4→1 · 25′→3′ · 15′→20″ · 37→1 |
| **Khung kể chuyện trượt vào** (mốc giờ, nhân vật, lời kể, rồi mới tới lời giải) | Cảnh 3–6 |
| **5 lớp xác thực chuyển trạng thái tuần tự** | Cảnh 3 — thiết bị → mạng → GPS → ca → khuôn mặt |
| **Lưới số trước → sau** | Cảnh 6 (ba con số OKR), 11 (bốn con số kết) |
| **Sơ đồ kiến trúc node sáng dần** | Cảnh 9 |
| **Ken Burns** (ảnh bìa chậm rội ra) | Cảnh 1 |
| **Nền gradient + lưới chạy chậm** | Cảnh 1, 10, 11 |

Điều khiển: `←/→` chuyển cảnh · `G` ghi chú thuyết trình (panel trôi ở góc phải) ·
`F` toàn màn · chấm vào thanh dot để nhảy cảnh · đổi theme runtime trên thanh công cụ.

```bash
cd mockups && python3 -m http.server 8899
# http://localhost:8899/deck/live.html
```

### 5b. Bản tĩnh — dùng để xuất PDF hoặc gửi file

**`mockups/deck/index.html`** — 11 slide 1440×810.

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
| *"Đã có ca/giờ đặc biệt cho một ngày"* | Chưa có | *"Có thêm ngày lễ cả công ty + sửa hàng loạt; ca/giờ đặc biệt một ngày nằm trong roadmap"* |
| *"Đổi quy định áp dụng hồi tố theo ngày hiệu lực"* | Hiện áp dụng ngay khi lưu | *"Có lưu ngày hiệu lực, version, rollback; chưa hồi tố"* |
| *"Có nhắc qua Zalo/SMS"* | Chưa | *"In-app, email digest 08:00, web push"* |

---

## 8. Phụ lục — Bảng số liệu đã đối chiếu

| Con số | Giá trị | Nguồn kiểm chứng |
|---|---|---|
| Số màn hình | 45 | `mockups/index.html` (45 section `id="s…"`) |
| Màn hình redesign (HTML file) | 40 | `mockups/redesign/screens/*.html` |
| API endpoint | 223 | đếm `@*Mapping` trong core-service |
| Bảng CSDL | 40 | `information_schema.tables` (`pulse_db`) |
| Migration Flyway | 92 | `db/migration/*.sql` |
| Quy định | 19 | `GET /api/v1/rules` |
| Trường cấu hình của 13 quy định | 103 | `GET /api/v1/rules` → `currentValue` |
| Controller / Entity | 21 / 39 | đếm file trong core-service |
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
| Dòng code | ~65.000 | 28.257 Java (176 file) + 36.779 TS/TSX (108 file) |

> **Lưu ý:** các số này lấy từ hệ thống đang chạy ngày 01/12/2026. Trước khi trình bày,
> chạy lại `bash scripts/check-consistency.sh` và đếm lại nếu có thay đổi.
