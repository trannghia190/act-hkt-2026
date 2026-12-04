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
  | 'WFH'
  | 'LATE_EARLY'
  | 'ADJUST'
  | 'BULK_APPROVE'
  | 'BULK_REJECT'
  | 'PENDING'
  | 'CAPABILITIES'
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

/** Đơn KHÔNG phải nghỉ phép: WFH · đi muộn/về sớm · bổ sung chấm công. */
export interface ParsedRequest {
  type: 'WFH' | 'LATE_EARLY' | 'ADJUST';
  startDate: string;
  endDate: string;
  halfDay: boolean;
  halfDayPeriod: HalfDayPeriod;
  /** Số phút — chỉ dùng cho LATE_EARLY. */
  minutes: number;
  /** LATE | EARLY cho đi muộn/về sớm; IN | OUT cho bổ sung giờ. */
  kind: 'LATE' | 'EARLY' | 'IN' | 'OUT';
  time: string;
  reason: string;
}

export interface ParsedCommand {
  intent: AssistantIntent;
  raw: string;
  leave?: ParsedLeave;
  /** Đơn WFH / đi muộn / bổ sung công (nếu intent là một trong các loại này). */
  request?: ParsedRequest;
  /** Tháng dạng YYYY-MM cho các intent tra cứu (nếu người dùng nêu). */
  month?: string;
  /** Phạm vi quota cho intent MY_QUOTA. */
  quota?: QuotaScope;
  /** Câu hỏi hướng tới "còn lại bao nhiêu" (khác với "đã dùng bao nhiêu") cho MY_QUOTA. */
  remaining?: boolean;
  /** Lý do (cho hành động hàng loạt từ chối) — trích từ câu nói nếu có. */
  reason?: string;
  /** Phạm vi đơn chờ duyệt: 'MY' = đơn của tôi; undefined = tuỳ vai trò. */
  scope?: 'MY' | 'INBOX';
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
  // Thứ tự cụ thể → chung, để "nghỉ bù"/"không lương"… không bị nhầm thành phép năm.
  if (/\b(om|benh|sick)\b/.test(t)) return 'S';
  if (/\b(vo sinh|co vo sinh)\b/.test(t)) return 'PL';
  if (/\b(thai san)\b/.test(t)) return 'ML';
  if (/\b(khong luong|khong huong luong)\b/.test(t)) return 'UP';
  if (/\b(hieu hi)\b/.test(t)) return 'HIEU';
  if (/\b(tang gia|tang le)\b/.test(t)) return 'TANG';
  if (/\b(nghi bu|nghi den bu)\b/.test(t)) return 'RO';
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
    case 'PL':
      return 'Nghỉ khi có vợ sinh';
    case 'NL':
      return 'Nghỉ lễ, tết';
    case 'RO':
      return 'Nghỉ bù';
    case 'UP':
      return 'Nghỉ không lương';
    case 'HIEU':
      return 'Hiếu hỉ';
    case 'TANG':
      return 'Tang gia';
    default:
      return 'Việc cá nhân';
  }
}

/** Dựng Date từ bộ ba dd/mm/(yy) — null nếu không hợp lệ. */
function dateFromParts(ddRaw: string, mmRaw: string, yyRaw: string | undefined, base: Date = new Date()): Date | null {
  const dd = Number(ddRaw);
  const mm = Number(mmRaw);
  let yy = yyRaw ? Number(yyRaw) : base.getFullYear();
  if (yy < 100) yy += 2000;
  const d = new Date(yy, mm - 1, dd);
  if (!isNaN(d.getTime()) && d.getDate() === dd && d.getMonth() === mm - 1) return d;
  return null;
}

/** Ngày làm việc cuối của chuỗi `count` ngày làm việc bắt đầu từ `start` (T2–T6). */
function endOfWorkingDays(start: Date, count: number): Date {
  const d = new Date(start.getFullYear(), start.getMonth(), start.getDate());
  let remaining = Math.max(1, count);
  const isWork = (x: Date) => x.getDay() !== 0 && x.getDay() !== 6;
  // Nếu ngày bắt đầu rơi vào cuối tuần, đếm từ ngày làm việc kế tiếp.
  while (true) {
    if (isWork(d)) {
      remaining -= 1;
      if (remaining === 0) return d;
    }
    d.setDate(d.getDate() + 1);
  }
}

/**
 * Khoảng ngày nghỉ: ưu tiên "từ 25/12 đến 27/12", rồi "N ngày (làm việc)", rồi 1 ngày.
 * Số đứng TRƯỚC chữ "ngày" = số lượng ngày; "ngày 25" = ngày trong tháng (không nhầm).
 */
function parseDateRange(raw: string): { start: Date; end: Date } {
  const t = stripDiacritics(raw).toLowerCase().replace(/\s+/g, ' ');
  const range = t.match(
    /(\d{1,2})\s*[/\-.]\s*(\d{1,2})(?:\s*[/\-.]\s*(\d{2,4}))?\s*(?:den|toi|->|→|\bto\b)\s*(\d{1,2})\s*[/\-.]\s*(\d{1,2})(?:\s*[/\-.]\s*(\d{2,4}))?/,
  );
  if (range) {
    const s = dateFromParts(range[1], range[2], range[3]);
    const e = dateFromParts(range[4], range[5], range[6]);
    if (s && e && e.getTime() >= s.getTime()) return { start: s, end: e };
  }
  const start = parseDate(raw);
  const count = t.match(/(\d{1,3})\s*ngay\b/);
  if (count) {
    const n = Number(count[1]);
    if (n >= 1 && n <= 60) return { start, end: endOfWorkingDays(start, n) };
  }
  return { start, end: start };
}

function parseLeave(raw: string): ParsedLeave {
  const t = stripDiacritics(raw).toLowerCase();
  const halfDay = /\b(nua ngay|buoi sang|buoi chieu|sang nay|chieu nay|nghi sang|nghi chieu)\b/.test(t);
  const halfDayPeriod: HalfDayPeriod = /\b(chieu|chieu nay|buoi chieu|nghi chieu)\b/.test(t)
    ? 'AFTERNOON'
    : 'MORNING';
  const leaveType = parseLeaveType(t);
  const { start, end } = parseDateRange(raw);
  const startDate = toLocalIso(start);
  // Nghỉ nửa ngày chỉ có 1 ngày.
  const endDate = halfDay ? startDate : toLocalIso(end);
  return {
    startDate,
    endDate,
    halfDay,
    halfDayPeriod,
    leaveType,
    reason: defaultReason(leaveType),
  };
}

function parseWfhRequest(raw: string): ParsedRequest {
  const t = stripDiacritics(raw).toLowerCase();
  const halfDay = /\b(nua ngay|buoi sang|buoi chieu|sang nay|chieu nay)\b/.test(t);
  const halfDayPeriod: HalfDayPeriod = /\b(chieu|chieu nay|buoi chieu)\b/.test(t) ? 'AFTERNOON' : 'MORNING';
  const { start, end } = parseDateRange(raw);
  const startDate = toLocalIso(start);
  return {
    type: 'WFH',
    startDate,
    endDate: halfDay ? startDate : toLocalIso(end),
    halfDay,
    halfDayPeriod,
    minutes: 0,
    kind: 'LATE',
    time: '',
    reason: 'Làm việc từ xa',
  };
}

function parseLateEarlyRequest(raw: string): ParsedRequest {
  const t = stripDiacritics(raw).toLowerCase();
  const kind: 'LATE' | 'EARLY' = /\b(ve som|ra som|som hon)\b/.test(t) ? 'EARLY' : 'LATE';
  const m = t.match(/(\d{1,3})\s*phut/);
  const minutes = m ? Math.min(480, Math.max(1, Number(m[1]))) : 15;
  const d = parseDate(raw);
  const iso = toLocalIso(d);
  return {
    type: 'LATE_EARLY',
    startDate: iso,
    endDate: iso,
    halfDay: false,
    halfDayPeriod: 'MORNING',
    minutes,
    kind,
    time: kind === 'EARLY' ? '17:00' : '08:45',
    reason: kind === 'EARLY' ? 'Về sớm' : 'Đi muộn',
  };
}

function parseAdjustRequest(raw: string): ParsedRequest {
  const t = stripDiacritics(raw).toLowerCase();
  const kind: 'IN' | 'OUT' = /\bvao\b|check.?in|gio vao/.test(t) ? 'IN' : 'OUT';
  const d = parseDate(raw);
  const iso = toLocalIso(d);
  return {
    type: 'ADJUST',
    startDate: iso,
    endDate: iso,
    halfDay: false,
    halfDayPeriod: 'MORNING',
    minutes: 0,
    kind,
    time: kind === 'IN' ? '08:30' : '17:30',
    reason: 'Bổ sung chấm công',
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

  // 0) Hỏi "bạn làm được gì" → liệt kê khả năng + câu lệnh mẫu (không cần LLM).
  const isCapability =
    /(ban|may|cau|em) (co the|lam duoc|giup duoc|ho tro duoc) (lam )?(gi|nhung gi)/.test(t) ||
    /(co the|lam duoc|giup duoc) (gi|nhung gi)/.test(t) ||
    /(huong dan|cach dung|cau lenh mau|lenh mau|cac cau lenh|danh sach chuc nang|tro giup|\bhelp\b)/.test(t);
  if (isCapability) return { intent: 'CAPABILITIES', raw: text };

  // 0a) HÀNH ĐỘNG HÀNG LOẠT cho quản lý/HR — nhận diện sớm để câu "duyệt tất cả đơn
  //     nghỉ phép" không bị nhánh LEAVE/tạo đơn nuốt mất. Phải có từ chỉ "toàn bộ".
  const bulkWord = /(tat ca|het|toan bo)/.test(t);
  const approveVerb = /(duyet|phe duyet|approve)/.test(t);
  const rejectVerb = /(tu choi|huy|huy bo|reject)/.test(t);
  const mentionsRequest = /(don|yeu cau|request)/.test(t);
  const queryish = /(xem|liet ke|danh sach|bao nhieu|con may|da duyet|da tu choi)/.test(t);
  if (bulkWord && mentionsRequest && !queryish && (approveVerb || rejectVerb)) {
    if (rejectVerb && !approveVerb) {
      const rm = text.match(/(?:vì|lý do|lí do|ly do)\s*[:\-]?\s*(.+)$/i);
      return { intent: 'BULK_REJECT', raw: text, reason: rm ? rm[1].trim().slice(0, 200) : undefined };
    }
    return { intent: 'BULK_APPROVE', raw: text };
  }

  // 0a2) HỎI "có đơn nào đang chờ duyệt không". Nhân viên → đơn của tôi;
  //      quản lý/HR (không nói "của tôi") → hộp duyệt của họ (client quyết theo vai trò).
  const pendingWord = /(cho duyet|cho duoc duyet|dang cho duyet|chua duyet|duyet chua|cho xu ly)/.test(t);
  if (pendingWord && !bulkWord) {
    const own = /(cua (toi|em|minh)|don (cua )?(toi|em|minh)|(toi|minh|em) (co|con|da|dang|vua) (gui|tao|nop))/.test(t);
    return { intent: 'PENDING', raw: text, scope: own ? 'MY' : undefined };
  }

  // 0b) Câu hỏi GỘP nhiều chủ đề → nhường cho LLM lập kế hoạch (nhiều nguồn + tổng hợp).
  //     Chỉ nhận khi có từ nối rõ ràng và ≥2 chủ đề tra cứu khác nhau, tránh nuốt câu đơn.
  const hasConjunction = /( va | voi | cung luc|dong thoi|kem theo|,)/.test(` ${t} `);
  const topicCount = [
    /phep/.test(t),
    /(wfh|lam viec tu xa|di muon|ve som|bo sung cong)/.test(t),
    /(bang cong|timesheet|lich cong)/.test(t),
    /(lich nhom|lich team)/.test(t),
    /ca lam/.test(t),
    /(nghi phep|nghi om|nghi le|nghi bu)/.test(t),
  ].filter(Boolean).length;
  if (hasConjunction && topicCount >= 2) return { intent: 'HELP', raw: text };

  // 1) Hỏi phép còn lại — phải có "phép" + một cụm hỏi số lượng
  // "hạn nộp/hạn gửi" là câu hỏi QUY ĐỊNH (không phải số dư phép); shift giờ làm KHÔNG
  // còn là rule (đọc từ bảng shifts) nên không đưa vào policy-like.
  const isPolicyLike = /(quy dinh|quy che|noi quy|chinh sach|bao truoc|ban kinh|han nop|han gui|nop truoc)/.test(t);
  const mentionsLeaveFund = /phep/.test(t) || /(ngay nghi|nghi con|con nghi|so ngay nghi)/.test(t);
  const asksCount = /(bao nhieu|con may|may ngay|con lai|so du|con khong|het phep|con bao nhieu)/.test(t);
  const isBalance =
    mentionsLeaveFund &&
    !isPolicyLike &&
    (asksCount || /phep con|con phep|phep nam con|nghi con|con nghi/.test(t));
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
  if (/(ca (cua )?(toi|em|minh)|ca lam (cua )?(toi|em|minh)|ca hom nay|lich lam hom nay|hom nay.*ca lam|gio (lam|lam viec|vao ca|tan ca|vao|tan))/.test(t))
    return withMonth('MY_SHIFT');
  if (/(bang cong|lich cong|timesheet|may cong|tong cong|so cong|di lam may ngay|vang may ngay|cham cong thang)/.test(t))
    return withMonth('MY_TIMESHEET');
  if (/(lich nhom|lich team|lich lam nhom|nhom (minh|toi|em)|ai nghi|dong nghiep.*nghi|lich truc|team.*(nghi|lich))/.test(t))
    return withMonth('TEAM_SCHEDULE');

  // 2b) Hạn mức đã dùng: WFH / đi muộn / bổ sung công (dữ liệu từ /requests/my-quota).
  //     Chỉ nhận khi có từ khoá chủ đề + cụm hỏi số lượng, để không nuốt lệnh tạo đơn.
  const quotaTopics: QuotaScope[] = [];
  if (/(wfh|lam viec tu xa|remote|work from home|o nha|lam o nha|lam viec o nha|tai nha)/.test(t)) quotaTopics.push('WFH');
  if (/(di muon|ve som|tre gio|late)/.test(t)) quotaTopics.push('LATE_EARLY');
  if (/(bo sung cong|bo sung cham cong|cham cong bu|quen cham cong)/.test(t)) quotaTopics.push('ADJUST');
  const askingCount =
    /(bao nhieu|may (ngay|lan|luot)|da (dang ky|lam|gui|su dung|dung)|con (may|bao nhieu|luot)|han muc|toi da|muc toi da|het luot|nhu the nao|ra sao|tinh hinh)/.test(t);
  if (quotaTopics.length > 0 && askingCount) {
    const quota: QuotaScope = quotaTopics.length > 1 ? 'ALL' : quotaTopics[0];
    const remaining = /\bcon\b/.test(t) && /(duoc|the|lai|may|bao nhieu|luot|ngay)/.test(t);
    return { intent: 'MY_QUOTA', raw: text, quota, remaining };
  }

  // 2b2) TẠO ĐƠN không phải nghỉ phép: WFH · đi muộn/về sớm · bổ sung chấm công.
  //      Chỉ nhận khi có dấu hiệu TẠO ĐƠN (động từ) hoặc có ngày cụ thể — để câu hỏi
  //      hạn mức (đã xử lý ở trên) không bị biến thành tạo đơn.
  // KHÔNG dùng "bao" trần — "bao nhiêu" cũng chứa "bao" nên sẽ biến câu hỏi số lượng thành tạo đơn.
  const hasCreateCue = /(tao don|xin|dang ky|lam don|gui don|tao yeu cau|dat lich|bao nghi|bao wfh|bao cham cong)/.test(t);
  // Câu hỏi số lượng (bao nhiêu/còn mấy…) không bao giờ là tạo đơn.
  const isQuotaAsk = /(bao nhieu|con may|may (ngay|lan|luot)|con lai|con (may|bao nhieu|luot))/.test(t);
  const hasDateLike =
    /(hom nay|hom qua|mai|ngay kia|thu [2-7]|chu nhat|ngay \d{1,2}|\d{1,2}\s*\/\s*\d{1,2}|nua ngay|sang nay|chieu nay)/.test(t);

  if (!isQuotaAsk && /(wfh|lam viec tu xa|remote|o nha|lam o nha|lam viec o nha|tai nha)/.test(t)
      && (hasCreateCue || hasDateLike)) {
    return { intent: 'WFH', raw: text, request: parseWfhRequest(text) };
  }
  if (!isQuotaAsk && /(di muon|ve som|tre gio)/.test(t)
      && (hasCreateCue || hasDateLike || /\d{1,3}\s*phut/.test(t))) {
    return { intent: 'LATE_EARLY', raw: text, request: parseLateEarlyRequest(text) };
  }
  if (!isQuotaAsk && /(bo sung (cham )?cong|bo sung cham cong|quen cham cong|cham cong bu)/.test(t)
      && (hasCreateCue || hasDateLike)) {
    return { intent: 'ADJUST', raw: text, request: parseAdjustRequest(text) };
  }

  // 2c) Câu HỎI về quy định một loại nghỉ (không phải tạo đơn) → tra quy chế.
  const asksLeaveRule =
    /(nghi om|nghi le|thai san|nghi khong luong|hieu hi|tang gia|nghi bu|vo sinh|viec rieng)/.test(t) &&
    /(nhu the nao|ra sao|quy dinh|dieu kien|can gi|bao lau|the nao|chinh sach|toi da|han nop|may ngay|bao nhieu ngay)/.test(t);
  if (asksLeaveRule) return withMonth('POLICY');

  // 3) Tạo đơn nghỉ phép
  // "nghĩ" (suy nghĩ) và "nghỉ" (nghỉ ngơi) trùng nhau sau khi bỏ dấu; dùng chữ GỐC để
  // không biến câu tán gẫu ("tôi nghĩ…") thành đơn nghỉ. Chỉ nhận khi không phải "nghĩ".
  const rawLower = text.toLowerCase();
  const thinkNotRest = rawLower.includes('nghĩ') && !rawLower.includes('nghỉ');
  const isLeave = !thinkNotRest && /(tao don|xin nghi|lam don|gui don|tao yeu cau|dang ky nghi|xin phep|nghi phep|nghi om|nghi bu|nghi le|nghi khong luong|nghi thai san|nghi vo sinh|hieu hi|tang gia|nghi hom nay|nghi ngay|nghi sang|nghi chieu|nghi nua ngay|nghi that|don nghi)/.test(t);
  if (isLeave) {
    return { intent: 'LEAVE', raw: text, leave: parseLeave(text) };
  }

  return { intent: 'HELP', raw: text };
}
