/**
 * Nhãn hiển thị + kiểu nhập cho từng field của 13 quy định (S16/S19).
 * Mục tiêu: HR đọc/chỉnh bằng ngôn ngữ nghiệp vụ, không đọc JSON thô.
 * Field không khai báo ở đây sẽ được suy luận từ tên + giá trị (inferFieldMeta).
 */

export type FieldType = 'bool' | 'number' | 'time' | 'monthday' | 'text' | 'select' | 'tags';

export interface FieldMeta {
  label: string;
  hint?: string;
  unit?: string;
  type?: FieldType;
  min?: number;
  max?: number;
  step?: number;
  options?: { value: string; label: string }[];
  /** Gợi ý cho editor dạng tag. */
  suggestions?: 'teams';
}

export const FIELD_META: Record<string, Record<string, FieldMeta>> = {
  approval_flow: {
    sla_hours: { label: 'Hạn xử lý đơn', unit: 'giờ', type: 'number', hint: 'Quá hạn này đơn được nhắc người duyệt' },
    allow_self_approval: { label: 'Cho phép quản lý tự duyệt đơn của mình', type: 'bool', hint: 'Bật: cấp quản lý trở lên được duyệt đơn do chính mình gửi — đơn hiện trong hộp thư duyệt của họ' },
    self_approval_min_role: {
      label: 'Vai trò tối thiểu được tự duyệt', type: 'select',
      options: [
        { value: 'MANAGER', label: 'Manager trở lên' },
        { value: 'EXECUTIVE', label: 'Executive trở lên' },
        { value: 'HR_MANAGER', label: 'Trưởng/phó phòng Nhân sự trở lên' },
        { value: 'ADMIN', label: 'Chỉ Admin' },
      ],
      hint: 'Nhân sự có vai trò thấp hơn vẫn phải qua quản lý trực tiếp',
    },
    self_approval_scope: {
      label: 'Phạm vi tự duyệt', type: 'select',
      options: [
        { value: 'NO_MANAGER', label: 'Chỉ khi không có quản lý trực tiếp hợp lệ' },
        { value: 'ALWAYS', label: 'Mọi lúc' },
      ],
      hint: 'NO_MANAGER: đơn của quản lý cấp cao nhất (không ai duyệt được) mới tự duyệt; ALWAYS: mọi quản lý được tự duyệt đơn của mình',
    },
  },
  attendance_security: {
    require_internal_network: { label: 'Bắt buộc Wi-Fi/IP công ty', type: 'bool', hint: 'Chấm công chỉ hợp lệ khi dùng mạng nội bộ' },
    office_ip_prefixes: { label: 'Dải IP công ty', type: 'text', hint: 'Cách nhau dấu phẩy. Nhận tiền tố (10.0.), CIDR (172.20.0.0/16), mọi IPv6 (::/0) hoặc * (mọi IP)' },
    office_wifi_keywords: { label: 'Tên/BSSID Wi-Fi công ty', type: 'text', hint: 'Từ khoá cách nhau dấu phẩy — VD: act_office,act-office. Trình duyệt web không đọc được SSID nên thực tế chủ yếu dựa vào dải IP' },
    require_geofence: { label: 'Bắt buộc trong vùng GPS', type: 'bool' },
    office_lat: { label: 'Vĩ độ văn phòng (latitude)', type: 'number', hint: 'Lấy từ Google Maps: chuột phải đúng vị trí → click toạ độ → số đầu tiên là vĩ độ' },
    office_lng: { label: 'Kinh độ văn phòng (longitude)', type: 'number', hint: 'Số thứ hai trong cặp toạ độ Google Maps' },
    geofence_radius_m: { label: 'Bán kính vùng chấm công', unit: 'm', type: 'number', min: 10, hint: 'Khoảng cách tối đa từ toạ độ văn phòng để được chấm công' },
    gps_accuracy_tolerance_m: { label: 'Sai số GPS cho phép', unit: 'm', type: 'number', min: 0 },
    max_devices: { label: 'Số thiết bị tối đa / người', unit: 'thiết bị', type: 'number', min: 1 },
    require_face_verification: { label: 'Bắt buộc xác thực khuôn mặt', type: 'bool' },
    face_match_threshold: { label: 'Ngưỡng khớp khuôn mặt', unit: '%', type: 'number', min: 0, max: 100 },
    face_max_attempts: { label: 'Số lần thử khuôn mặt', unit: 'lần', type: 'number', min: 1 },
  },
  late_early: {
    max_count: { label: 'Số lần đi muộn tối đa', unit: 'lần/tháng', type: 'number', min: 0 },
    max_minutes: { label: 'Mức muộn tối đa được tạo đơn', unit: 'phút', type: 'number', min: 0 },
    submit_within_days: { label: 'Hạn nộp đơn', unit: 'ngày', type: 'number', min: 0 },
  },
  leave_accrual: {
    base_days_per_year: { label: 'Phép chuẩn mỗi năm', unit: 'ngày', type: 'number', min: 0 },
    accrual_on: { label: 'Cộng phép vào ngày', unit: 'trong tháng', type: 'number', min: 1, max: 28 },
  },
  leave_carryover: {
    keep_all_until: { label: 'Giữ đủ phép tồn đến', type: 'monthday', hint: 'Định dạng MM-DD, ví dụ 04-01 = 1 tháng 4' },
    max_keep_from: { label: 'Bắt đầu giới hạn phép tồn từ', type: 'monthday', hint: 'Sau mốc này chỉ giữ tối đa số ngày bên dưới' },
    max_keep_days: { label: 'Số ngày tồn được giữ tối đa', unit: 'ngày', type: 'number', min: 0 },
    expire_from: { label: 'Phép tồn hết hiệu lực từ', type: 'monthday', hint: 'Từ mốc này phép tồn còn lại bị xoá' },
    prioritize_carryover: { label: 'Ưu tiên trừ phép tồn trước', type: 'bool', hint: 'Khi nghỉ, trừ phép tồn năm cũ trước phép năm nay' },
  },
  leave_position_bonus: {
    manager_bonus_days: {
      label: 'Phép thêm cho quản lý',
      unit: 'ngày',
      type: 'number',
      min: 0,
      hint: 'Áp dụng cho nhân viên được bật cờ "Quản lý con người" trong Hồ sơ nhân viên',
    },
    position_bonus_days: { label: 'Phép thêm theo chức vụ', unit: 'ngày', type: 'number', min: 0 },
  },
  leave_request: {
    max_advance_days: { label: 'Số ngày được xin trước tối đa', unit: 'ngày', type: 'number', min: 0, max: 365 },
  },
  leave_seniority: {
    interval_years: { label: 'Mốc thâm niên', unit: 'năm/lần', type: 'number', min: 1 },
    days_per_interval: { label: 'Phép thâm niên mỗi mốc', unit: 'ngày', type: 'number', min: 0 },
  },
  leave_type_defaults: {
    submit_within_days: { label: 'Hạn nộp đơn', unit: 'ngày', type: 'number', min: 0 },
  },
  makeup: {
    max_count: { label: 'Số lần bổ sung tối đa', unit: 'lần/tháng', type: 'number', min: 0 },
    deadline_working_days: { label: 'Hạn nộp bổ sung', unit: 'ngày làm việc', type: 'number', min: 0 },
  },
  notification: {
    max_push_per_day: { label: 'Số push tối đa mỗi ngày', unit: 'push/ngày', type: 'number', min: 0 },
    manager_max_push_per_day: { label: 'Số push tối đa mỗi ngày (quản lý)', unit: 'push/ngày', type: 'number', min: 0 },
    quiet_hours_start: { label: 'Bắt đầu giờ yên tĩnh', type: 'time' },
    quiet_hours_end: { label: 'Kết thúc giờ yên tĩnh', type: 'time' },
    dedupe_window_hours: { label: 'Gộp thông báo trùng trong', unit: 'giờ', type: 'number', min: 0 },
  },
  payroll_period: {
    close_day: { label: 'Ngày chốt kỳ tháng trước', unit: 'ngày', type: 'number', min: 1, max: 28 },
    lock_delay_days: { label: 'Tự khoá bảng công sau khi chốt', unit: 'ngày', type: 'number', min: 0 },
    dispute_window_days: { label: 'Hạn khiếu nại sau khi chốt', unit: 'ngày', type: 'number', min: 0 },
    allow_adjust_after_lock: { label: 'Cho phép điều chỉnh sau khi khoá', type: 'bool' },
  },
  wfh: {
    max_count: { label: 'Số ngày WFH tối đa', unit: 'ngày/tuần', type: 'number', min: 0 },
    submit_within_days: { label: 'Hạn nộp đơn WFH', unit: 'ngày', type: 'number', min: 0 },
  },
};

/** "max_keep_days" → "Max keep days" — chỉ dùng khi field chưa có nhãn khai báo. */
export const humanizeFieldKey = (key: string): string =>
  key.replace(/_/g, ' ').replace(/^\w/, (c) => c.toUpperCase());

export function inferFieldMeta(key: string, value: unknown): FieldMeta {
  const label = humanizeFieldKey(key);
  if (typeof value === 'boolean') return { label, type: 'bool' };
  if (typeof value === 'number') {
    if (/_days?$/.test(key)) return { label, type: 'number', unit: 'ngày' };
    if (/_hours$/.test(key)) return { label, type: 'number', unit: 'giờ' };
    if (/_minutes$/.test(key)) return { label, type: 'number', unit: 'phút' };
    if (/_m$/.test(key)) return { label, type: 'number', unit: 'm' };
    return { label, type: 'number' };
  }
  if (typeof value === 'string') {
    if (/^\d{2}:\d{2}$/.test(value)) return { label, type: 'time' };
    if (/^\d{2}-\d{2}$/.test(value)) return { label, type: 'monthday' };
    return { label, type: 'text' };
  }
  if (Array.isArray(value)) {
    return { label, type: 'tags', suggestions: key === 'teams' ? 'teams' : undefined };
  }
  return { label, type: 'text' };
}

export const fieldMeta = (ruleKey: string, field: string, value: unknown): FieldMeta =>
  FIELD_META[ruleKey]?.[field] ?? inferFieldMeta(field, value);

/** Chuỗi đọc được cho trang tra cứu S19. */
export function formatFieldValue(meta: FieldMeta, value: unknown): string {
  if (value === null || value === undefined) return '—';
  if (typeof value === 'boolean') return value ? 'Bật' : 'Tắt';
  if (Array.isArray(value)) {
    return value.join(', ') || '—';
  }
  if (meta.type === 'select' && meta.options) {
    return meta.options.find((o) => o.value === String(value))?.label ?? String(value);
  }
  const text = String(value);
  return meta.unit ? `${text} ${meta.unit}` : text;
}
