/**
 * Bộ phân loại lệnh của trợ lý ảo — THUẦN RULE, không gọi AI/LLM.
 *
 * Lý do: dự án chốt "không dùng AI cho nghiệp vụ". Trợ lý chỉ là một cách *nhập liệu*
 * nhanh hơn; còn quyết định (quota phép, duyệt đơn) vẫn nằm ở backend rule engine và
 * con người xác nhận trên form trước khi gửi.
 *
 * Phạm vi MVP: 2 intent lõi
 *  - BALANCE: hỏi số phép còn lại  → gọi /leaves/my-balance rồi đọc kết quả
 *  - LEAVE:   tạo đơn nghỉ phép      → mở form điền sẵn để người dùng sửa & gửi
 *  - HELP:    không hiểu → gợi ý các câu mẫu
 */

export type AssistantIntent =
  | 'LEAVE'
  | 'BALANCE'
  | 'NAME'
  | 'LEAVE_TYPES'
  | 'POLICY'
  | 'MY_TIMESHEET'
  | 'MY_STATUS'
  | 'MY_SHIFT'
  | 'MY_QUOTA'
  | 'TEAM_SCHEDULE'
  | 'HELP';

export type HalfDayPeriod = 'MORNING' | 'AFTERNOON';

/** Phạm vi quota tra cứu (dữ liệu từ /requests/my-quota). */
export type QuotaScope = 'WFH' | 'LATE_EARLY' | 'ADJUST' | 'ALL';

export interface ParsedLeave {
  /** yyyy-mm-dd (giờ địa phương, không phải UTC) */
  startDate: string;
  endDate: string;
  halfDay: boolean;
  halfDayPeriod: HalfDayPeriod;
  leaveType: string;
  reason: string;
}

export interface ParsedCommand {
  intent: AssistantIntent;
  raw: string;
  leave?: ParsedLeave;
  /** Tháng dạng YYYY-MM cho các intent tra cứu (nếu người dùng nêu). */
  month?: string;
  /** Phạm vi quota cho intent MY_QUOTA. */
  quota?: QuotaScope;
}

/** Bỏ dấu tiếng Việt (kể cả đ/Đ vì NFD không tách được) để so khớp từ khoá bền hơn. */
export function stripDiacritics(s: string): string {
  // Lọc dấu kết hợp U+0300–U+036F bằng mã điểm (tránh nhúng ký tự dấu vào source),
  // rồi thay đ/Đ vì NFD không tách được.
  const noMarks = Array.from(s.normalize('NFD'))
    .filter((ch) => {
      const code = ch.charCodeAt(0);
      return !(code >= 0x0300 && code <= 0x036f);
    })
    .join('');
  return noMarks.replace(/[đĐ]/g, 'd');
}

const addDays = (base: Date, days: number): Date => {
  const d = new Date(base.getFullYear(), base.getMonth(), base.getDate());
  d.setDate(d.getDate() + days);
  return d;
};

export function toLocalIso(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

/** Số ngày làm việc (T2–T6) trong khoảng [start, end], tối thiểu 1. */
export function workingDaysBetween(startIso: string, endIso: string): number {
  if (!startIso || !endIso) return 1;
  const start = new Date(startIso + 'T00:00:00');
  const end = new Date(endIso + 'T00:00:00');
  if (isNaN(start.getTime()) || isNaN(end.getTime()) || end < start) return 1;
  let count = 0;
  const cursor = new Date(start);
  while (cursor <= end) {
    const dow = cursor.getDay(); // 0 CN, 6 T7
    if (dow !== 0 && dow !== 6) count += 1;
    cursor.setDate(cursor.getDate() + 1);
  }
  return Math.max(1, count);
}

/**
 * Tìm một ngày trong câu nói. Ưu tiên từ khoá tương đối, rồi tới dd/mm, rồi "ngày N".
 * Không tìm thấy → hôm nay.
 */
export function parseDate(text: string, base: Date = new Date()): Date {
  const t = stripDiacritics(text).toLowerCase();

  if (/\bhom qua\b/.test(t)) return addDays(base, -1);
  if (/\bhom nay\b/.test(t) || /\bhnay\b/.test(t) || /\bhom ni\b/.test(t)) return addDays(base, 0);
  if (/\bngay kia\b/.test(t) || /\bmot\b/.test(t)) return addDays(base, 2);
  if (/\bngay mai\b/.test(t) || /\bmai\b/.test(t)) return addDays(base, 1);

  // dd/mm hoặc dd/mm/yyyy hoặc dd-mm
  const numeric = t.match(/(\d{1,2})\s*[/\-.]\s*(\d{1,2})(?:\s*[/\-.]\s*(\d{2,4}))?/);
  if (numeric) {
    const dd = Number(numeric[1]);
    const mm = Number(numeric[2]);
    let yy = numeric[3] ? Number(numeric[3]) : base.getFullYear();
    if (yy < 100) yy += 2000;
    const d = new Date(yy, mm - 1, dd);
    if (!isNaN(d.getTime()) && d.getDate() === dd && d.getMonth() === mm - 1) return d;
  }

  // "ngày 25" / "mùng 25" → tháng hiện tại
  const dayOnly = t.match(/(?:ngay|mung|ngay mung)\s+(\d{1,2})\b/);
  if (dayOnly) {
    const dd = Number(dayOnly[1]);
    const d = new Date(base.getFullYear(), base.getMonth(), dd);
    if (!isNaN(d.getTime()) && d.getDate() === dd) return d;
  }

  return addDays(base, 0);
}

function parseLeaveType(t: string): string {
  if (/\b(om|benh|sick)\b/.test(t)) return 'S';
  if (/\b(thai san)\b/.test(t)) return 'ML';
  if (/\b(viec rieng|rieng)\b/.test(t)) return 'CL';
  if (/\b(nghi le|le tet|nghi le tet)\b/.test(t)) return 'NL';
  // "phép", "phép năm", "annual" và mặc định
  return 'AL';
}

function defaultReason(leaveType: string): string {
  switch (leaveType) {
    case 'S':
      return 'Nghỉ ốm';
    case 'CL':
      return 'Việc riêng';
    case 'ML':
      return 'Nghỉ thai sản';
    case 'NL':
      return 'Nghỉ lễ, tết';
    default:
      return 'Việc cá nhân';
  }
}

function parseLeave(raw: string): ParsedLeave {
  const t = stripDiacritics(raw).toLowerCase();
  const halfDay = /\b(nua ngay|buoi sang|buoi chieu|sang nay|chieu nay|nghi sang|nghi chieu)\b/.test(t);
  const halfDayPeriod: HalfDayPeriod = /\b(chieu|chieu nay|buoi chieu|nghi chieu)\b/.test(t)
    ? 'AFTERNOON'
    : 'MORNING';
  const leaveType = parseLeaveType(t);
  const d = parseDate(raw);
  const startDate = toLocalIso(d);
  return {
    startDate,
    endDate: startDate,
    halfDay,
    halfDayPeriod,
    leaveType,
    reason: defaultReason(leaveType),
  };
}

const monthIso = (d: Date): string =>
  `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;

/** Tìm tháng nhắc tới ("tháng 11", "tháng trước", "11/2026"). Mặc định: undefined. */
export function parseMonth(text: string, base: Date = new Date()): string | undefined {
  const t = stripDiacritics(text).toLowerCase();

  const mmYyyy = t.match(/(\d{1,2})\s*[/\-]\s*(\d{4})/);
  if (mmYyyy) {
    const mm = Number(mmYyyy[1]);
    const yy = Number(mmYyyy[2]);
    if (mm >= 1 && mm <= 12) return `${yy}-${String(mm).padStart(2, '0')}`;
  }
  const thang = t.match(/thang\s+(\d{1,2})\b/);
  if (thang) {
    const mm = Number(thang[1]);
    if (mm >= 1 && mm <= 12) return `${base.getFullYear()}-${String(mm).padStart(2, '0')}`;
  }
  if (/thang truoc|thang vua roi/.test(t)) {
    return monthIso(new Date(base.getFullYear(), base.getMonth() - 1, 1));
  }
  if (/thang nay|thang hien tai/.test(t)) return monthIso(base);
  return undefined;
}

export function parseCommand(raw: string): ParsedCommand {
  const text = (raw || '').trim();
  const t = stripDiacritics(text).toLowerCase().replace(/\s+/g, ' ');

  // 0) Hỏi tên trợ lý — CHỈ lúc này trợ lý mới xưng danh.
  const isNameAsk =
    /(ten (gi|la gi|ban|may|cau|em|cua (ban|may|cau|em))|(ban|may|cau|em) ten|(ban|may|cau|em) la ai|who are you)/.test(t);
  if (isNameAsk) return { intent: 'NAME', raw: text };

  // 0b) Câu hỏi GỘP nhiều chủ đề → nhường cho LLM lập kế hoạch (nhiều nguồn + tổng hợp).
  //     Chỉ nhận khi có từ nối rõ ràng và ≥2 chủ đề tra cứu khác nhau, tránh nuốt câu đơn.
  const hasConjunction = /( va | voi | cung luc|dong thoi|kem theo|,)/.test(` ${t} `);
  const topicCount = [
    /phep/.test(t),
    /(wfh|lam viec tu xa|di muon|ve som|bo sung cong)/.test(t),
    /(bang cong|timesheet|lich cong)/.test(t),
    /(lich nhom|lich team)/.test(t),
  ].filter(Boolean).length;
  if (hasConjunction && topicCount >= 2) return { intent: 'HELP', raw: text };

  // 1) Hỏi phép còn lại — phải có "phép" + một cụm hỏi số lượng
  const isPolicyLike = /(quy dinh|quy che|noi quy|chinh sach|bao truoc|ban kinh|gio lam viec|gio vao ca|gio tan ca)/.test(t);
  const isBalance =
    /phep/.test(t) &&
    !isPolicyLike &&
    (/(bao nhieu|con may|may ngay|con lai|so du|con khong|het phep)/.test(t) ||
      /phep con|con phep|phep nam con/.test(t));
  if (isBalance) return { intent: 'BALANCE', raw: text };

  // 2) Tra cứu (rule-first — chạy KHÔNG cần LLM; dữ liệu lấy từ endpoint có sẵn)
  const month = parseMonth(text);
  const withMonth = (intent: AssistantIntent): ParsedCommand => ({ intent, raw: text, month });

  if (/(cac loai|nhung loai|may loai|bao nhieu loai|loai (nghi|phep)|danh muc (nghi|loai phep))/.test(t))
    return withMonth('LEAVE_TYPES');
  if (isPolicyLike || /(quy trinh|cham cong.*(may gio|bao nhieu met))/.test(t))
    return withMonth('POLICY');
  if (/(da cham cong|cham cong chua|check.?in chua|vao lam chua|trang thai cham cong|hom nay.*(cham cong|vao lam))/.test(t))
    return withMonth('MY_STATUS');
  if (/(ca (cua )?(toi|em|minh)|ca lam (cua )?(toi|em|minh)|ca hom nay|lich lam hom nay|hom nay.*ca lam)/.test(t))
    return withMonth('MY_SHIFT');
  if (/(bang cong|lich cong|timesheet|may cong|tong cong|so cong|di lam may ngay|vang may ngay|cham cong thang)/.test(t))
    return withMonth('MY_TIMESHEET');
  if (/(lich nhom|lich team|lich lam nhom|nhom (minh|toi|em)|ai nghi|dong nghiep.*nghi|lich truc|team.*(nghi|lich))/.test(t))
    return withMonth('TEAM_SCHEDULE');

  // 2b) Hạn mức đã dùng: WFH / đi muộn / bổ sung công (dữ liệu từ /requests/my-quota).
  //     Chỉ nhận khi có từ khoá chủ đề + cụm hỏi số lượng, để không nuốt lệnh tạo đơn.
  const quotaTopics: QuotaScope[] = [];
  if (/(wfh|lam viec tu xa|remote|work from home)/.test(t)) quotaTopics.push('WFH');
  if (/(di muon|ve som|tre gio|late)/.test(t)) quotaTopics.push('LATE_EARLY');
  if (/(bo sung cong|bo sung cham cong|cham cong bu|quen cham cong)/.test(t)) quotaTopics.push('ADJUST');
  const askingCount =
    /(bao nhieu|may (ngay|lan|luot)|da (dang ky|lam|gui|su dung|dung)|con (may|bao nhieu|luot)|han muc|toi da|muc toi da|het luot|nhu the nao|ra sao|tinh hinh)/.test(t);
  if (quotaTopics.length > 0 && askingCount) {
    const quota: QuotaScope = quotaTopics.length > 1 ? 'ALL' : quotaTopics[0];
    return { intent: 'MY_QUOTA', raw: text, quota };
  }

  // 3) Tạo đơn nghỉ phép
  const isLeave = /(tao don|xin nghi|lam don|gui don|tao yeu cau|dang ky nghi|xin phep|nghi phep|nghi om|nghi bu|nghi hom nay|nghi ngay|nghi sang|nghi chieu|nghi nua ngay|nghi that|don nghi)/.test(t);
  if (isLeave) {
    return { intent: 'LEAVE', raw: text, leave: parseLeave(text) };
  }

  return { intent: 'HELP', raw: text };
}
