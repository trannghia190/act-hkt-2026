/**
 * Hồi quy cho danh sách kỳ công của S15 — nguồn gốc lỗi "tháng 12/2026 không chọn được".
 * Trước đây <select> viết cứng 11/2026, 10/2026, 09/2026 nên sang kỳ mới là hỏng vĩnh viễn.
 * Chạy: node tests/frontend/test_period_options.mjs
 */
import { loadPeriodModule, loadExportModule } from './buildExport.mjs';

const { buildMonthOptions, shiftMonth, toMonthValue, toYm } = loadPeriodModule();
const { buildTimesheetExportData } = loadExportModule();

let passed = 0;
const failures = [];
function check(name, cond, detail = '') {
  if (cond) { passed++; console.log(`PASS ${name}`); }
  else { failures.push(name); console.log(`FAIL ${name}${detail ? ' — ' + detail : ''}`); }
}

const NOW = new Date(2026, 11, 2); // 02/12/2026 — ngày phát hiện lỗi

// A. Kỳ đang chạy phải có mặt và đứng đầu danh sách.
const opts = buildMonthOptions(NOW);
check('A1 kỳ đầu tiên là kỳ đang chạy 12/2026', opts[0] === '12/2026', opts[0]);
check('A2 đủ 12 kỳ', opts.length === 12, opts.length);
check('A3 kỳ cuối là 01/2026', opts[11] === '01/2026', opts[11]);
check('A4 không có kỳ tương lai', opts.every(v => v.slice(3) < '2027'), opts.join(','));
check('A5 không trùng kỳ', new Set(opts).size === opts.length);

// B. Dịch kỳ qua ranh giới năm.
check('B1 lùi 1 tháng qua năm mới', shiftMonth('01/2027', -1) === '12/2026', shiftMonth('01/2027', -1));
check('B2 tiến 1 tháng qua năm mới', shiftMonth('12/2026', 1) === '01/2027', shiftMonth('12/2026', 1));
check('B3 lùi 12 tháng', shiftMonth('12/2026', -12) === '12/2025', shiftMonth('12/2026', -12));

// C. Chuyển đổi định dạng giao diện ↔ API.
check('C1 Date → MM/YYYY', toMonthValue(new Date(2026, 8, 15)) === '09/2026', toMonthValue(new Date(2026, 8, 15)));
check('C2 MM/YYYY → YYYY-MM', toYm('09/2026') === '2026-09', toYm('09/2026'));
check('C3 toYm của mọi lựa chọn đúng tháng/năm', opts.every(v => {
  const [mm, yyyy] = v.split('/');
  return toYm(v) === `${yyyy}-${mm.padStart(2, '0')}`;
}), opts.join(','));

// D. Bất biến định dạng: parseMonth() của file xuất phải chấp nhận MỌI giá trị dropdown sinh ra.
//    Nếu ai đó đổi dropdown sang "YYYY-MM", ô kiểm này bắt được ngay thay vì lỗi lúc HR xuất Excel.
const row = {
  code: 'X', fullName: 'Test', department: 'D', team: 'T', positionName: '', managerCode: null,
  standardDays: 22, actualWorkDays: 0, paidLeaveDays: 0, holidayDays: 0, wfhDays: 0, lateCount: 0,
  penaltyLatePercent: 0, otWeekdayHours: 0, otWeekendHours: 0, totalPayrollDays: 0,
  status: 'OPEN', sickDays: 0, sickBhDays: 0, compDays: 0, unpaidDays: 0, maternityDays: 0,
  paternityDays: 0, specialLeaveDays: 0, totalDays: 0, remainingLeave: 12,
};
for (const v of opts) {
  let ok = true, err = '';
  try { buildTimesheetExportData([row], v, () => ''); } catch (e) { ok = false; err = e.message; }
  check(`D1 xuất Excel được với kỳ ${v}`, ok, err);
}

// E. Kỳ chưa có dữ liệu vẫn phải là một lựa chọn hợp lệ (kỳ mới mở chưa có attendance_logs).
const futureish = buildMonthOptions(new Date(2027, 0, 1))[0];
check('E1 sang 2027 vẫn lấy kỳ đang chạy làm mặc định', futureish === '01/2027', futureish);

console.log(`\n${passed} passed, ${failures.length} failed`);
if (failures.length) { console.log('Failed: ' + failures.join(', ')); process.exit(1); }
