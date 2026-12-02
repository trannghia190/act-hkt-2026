/**
 * Danh sách kỳ công của màn S15 — suy từ NGÀY HIỆN TẠI, không viết cứng tháng nào.
 *
 * Hai định dạng đang cùng tồn tại trong màn này nên phải quy về một nguồn:
 *  - "MM/YYYY" — giá trị của <select>, tên file Excel, và `parseMonth()` của timesheetExport
 *    (hàm này THROW nếu nhận định dạng khác).
 *  - "YYYY-MM" — tham số `month` của API và khoá so sánh với kỳ hiện tại.
 */

/** Date → "MM/YYYY". */
export const toMonthValue = (d: Date): string =>
  `${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;

/** "MM/YYYY" → "YYYY-MM" (định dạng API). */
export const toYm = (monthValue: string): string => {
  const [mm, yyyy] = monthValue.split('/');
  return `${yyyy}-${mm.padStart(2, '0')}`;
};

/** Dịch kỳ đi `delta` tháng, tự qua ranh giới năm. */
export const shiftMonth = (monthValue: string, delta: number): string => {
  const [mm, yyyy] = monthValue.split('/').map(Number);
  return toMonthValue(new Date(yyyy, mm - 1 + delta, 1));
};

/**
 * `backCount` kỳ gần nhất tính ngược từ kỳ hiện tại, mới nhất đứng đầu.
 * Không sinh kỳ tương lai: backend `assertPeriodClosed()` chặn chốt kỳ chưa kết thúc
 * và kỳ tương lai luôn rỗng, nên đưa vào chỉ thêm lựa chọn vô nghĩa.
 */
export const buildMonthOptions = (now: Date, backCount = 12): string[] => {
  const current = toMonthValue(now);
  return Array.from({ length: backCount }, (_, i) => shiftMonth(current, -i));
};
