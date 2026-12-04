/**
 * Kiểm chứng nhanh bộ phân loại câu lệnh (chạy bằng Node có hỗ trợ TS strip-types):
 *   node src/modules/attendance/assistant/intent.check.mjs
 * Không phải test framework — chỉ assert để bắt hồi quy intent.
 */
import { parseCommand, workingDaysBetween } from './intent.ts';

const results = [];
const check = (name, actual, expected) => {
  const ok = actual === expected;
  results.push({ ok, name, actual, expected });
};
const checkTruthy = (name, cond, detail = '') => {
  results.push({ ok: Boolean(cond), name, actual: detail, expected: 'truthy' });
};

check('phép còn lại', parseCommand('phép còn lại bao nhiêu').intent, 'BALANCE');
check('còn bao nhiêu ngày nghỉ', parseCommand('tôi còn bao nhiêu ngày nghỉ').intent, 'BALANCE');

const leave3 = parseCommand('xin phép nghỉ 3 ngày');
check('nghỉ 3 ngày → LEAVE', leave3.intent, 'LEAVE');
checkTruthy(
  'nghỉ 3 ngày → 3 ngày làm việc',
  leave3.leave && workingDaysBetween(leave3.leave.startDate, leave3.leave.endDate) === 3,
  leave3.leave ? `${leave3.leave.startDate}..${leave3.leave.endDate}` : 'no leave',
);

const range = parseCommand('nghỉ phép từ 25/12 đến 27/12');
check('khoảng ngày → LEAVE', range.intent, 'LEAVE');
checkTruthy(
  'khoảng 25/12→27/12',
  !!range.leave && range.leave.startDate.endsWith('-12-25') && range.leave.endDate.endsWith('-12-27'),
  range.leave ? `${range.leave.startDate}..${range.leave.endDate}` : 'no leave',
);

check('nghỉ bù → LEAVE', parseCommand('nghỉ bù ngày mai').intent, 'LEAVE');
check('nghỉ bù → mã RO', parseCommand('nghỉ bù ngày mai').leave?.leaveType, 'RO');
check('nghỉ không lương → mã UP', parseCommand('nghỉ không lương ngày mai').leave?.leaveType, 'UP');

const wfhQ = parseCommand('wfh tuần này mấy ngày');
check('wfh tuần này → MY_QUOTA', wfhQ.intent, 'MY_QUOTA');
check('wfh → quota WFH', wfhQ.quota, 'WFH');

const wfhRemain = parseCommand('còn WFH được mấy ngày');
check('còn WFH → MY_QUOTA', wfhRemain.intent, 'MY_QUOTA');
checkTruthy('còn WFH → remaining=true', wfhRemain.remaining === true, String(wfhRemain.remaining));

check('đi muộn tháng này → LATE_EARLY', parseCommand('tháng này đi muộn mấy lần').quota, 'LATE_EARLY');
check('quy định nghỉ ốm → POLICY', parseCommand('quy định nghỉ ốm như thế nào').intent, 'POLICY');
check('tổng hợp quy định chấm công → POLICY', parseCommand('tổng hợp các quy định về chấm công').intent, 'POLICY');
check('liệt kê toàn bộ quy định → POLICY', parseCommand('liệt kê toàn bộ quy định của công ty').intent, 'POLICY');
check('ca làm + lịch nhóm → HELP', parseCommand('ca làm của tôi và lịch nhóm').intent, 'HELP');
check('hạn nộp đơn nghỉ phép → POLICY', parseCommand('hạn nộp đơn nghỉ phép là mấy ngày').intent, 'POLICY');
check('giờ làm việc → MY_SHIFT', parseCommand('giờ làm việc là mấy giờ').intent, 'MY_SHIFT');
check('câu nghĩ lan man → HELP', parseCommand('tôi nghĩ hôm nay trời đẹp').intent, 'HELP');

// Tạo đơn 4 loại
check('tạo đơn wfh → WFH', parseCommand('tạo đơn wfh ngày mai').intent, 'WFH');
// "ở nhà" = WFH; câu hỏi "bao nhiêu" KHÔNG được biến thành tạo đơn.
const wfhHomeQ = parseCommand('tôi còn bao nhiêu ngày làm việc ở nhà');
check('còn bao nhiêu ngày làm việc ở nhà → MY_QUOTA', wfhHomeQ.intent, 'MY_QUOTA');
check('… → quota WFH', wfhHomeQ.quota, 'WFH');
check('… → remaining=true', wfhHomeQ.remaining, true);
check('làm việc ở nhà ngày mai → WFH', parseCommand('làm việc ở nhà ngày mai').intent, 'WFH');
check('làm việc từ xa → WFH', parseCommand('xin làm việc từ xa thứ 6').intent, 'WFH');
check('tạo đơn đi muộn → LATE_EARLY', parseCommand('tạo đơn đi muộn hôm nay').intent, 'LATE_EARLY');
const late20 = parseCommand('đi muộn 20 phút hôm qua');
check('đi muộn 20 phút → LATE_EARLY', late20.intent, 'LATE_EARLY');
check('đi muộn 20 phút → minutes 20', late20.request?.minutes, 20);
check('bổ sung chấm công → ADJUST', parseCommand('bổ sung chấm công hôm qua').intent, 'ADJUST');
check('tạo đơn nghỉ phép → LEAVE', parseCommand('tạo đơn nghỉ phép ngày mai').intent, 'LEAVE');
// Câu hỏi hạn mức vẫn không bị biến thành tạo đơn
check('còn mấy lần bổ sung → MY_QUOTA', parseCommand('còn mấy lần bổ sung chấm công').intent, 'MY_QUOTA');

// Hướng dẫn / khả năng
check('bạn có thể làm gì → CAPABILITIES', parseCommand('bạn có thể làm gì').intent, 'CAPABILITIES');
check('bạn làm được gì → CAPABILITIES', parseCommand('bạn làm được gì').intent, 'CAPABILITIES');
check('hướng dẫn sử dụng → CAPABILITIES', parseCommand('hướng dẫn sử dụng').intent, 'CAPABILITIES');
check('các câu lệnh mẫu → CAPABILITIES', parseCommand('các câu lệnh mẫu').intent, 'CAPABILITIES');

// Hành động hàng loạt (quản lý/HR)
check('duyệt tất cả đơn → BULK_APPROVE', parseCommand('duyệt tất cả đơn đang chờ').intent, 'BULK_APPROVE');
check('duyệt hết các đơn → BULK_APPROVE', parseCommand('duyệt hết các đơn').intent, 'BULK_APPROVE');
check('hủy tất cả đơn → BULK_REJECT', parseCommand('hủy tất cả đơn đang chờ').intent, 'BULK_REJECT');
check('từ chối toàn bộ đơn → BULK_REJECT', parseCommand('từ chối toàn bộ đơn').intent, 'BULK_REJECT');
const rejectReason = parseCommand('hủy tất cả đơn vì quá hạn');
check('… có lý do', rejectReason.reason, 'quá hạn');
check('xem tất cả đơn đã duyệt KHÔNG phải bulk', parseCommand('xem tất cả đơn đã duyệt').intent, 'HELP');

// Hỏi đơn chờ duyệt
check('có đơn nào chờ duyệt → PENDING', parseCommand('có đơn nào đang chờ duyệt không').intent, 'PENDING');
check('… scope mặc định (theo vai trò)', parseCommand('có đơn nào đang chờ duyệt không').scope, undefined);
check('đơn của tôi chờ duyệt → scope MY', parseCommand('đơn của tôi có chờ duyệt không').scope, 'MY');
check('đơn nghỉ phép của tôi duyệt chưa → scope MY', parseCommand('đơn nghỉ phép của tôi duyệt chưa').scope, 'MY');

let failed = 0;
for (const r of results) {
  if (!r.ok) {
    failed += 1;
    console.error(`✗ ${r.name}: got=${r.actual} expected=${r.expected}`);
  } else {
    console.log(`✓ ${r.name}`);
  }
}
console.log(`\n${results.length - failed}/${results.length} passed`);
if (failed > 0) process.exit(1);
