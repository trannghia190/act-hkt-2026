package com.act.pulse.modules.assistant.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Nhãn nghiệp vụ tiếng Việt cho các trường của rule catalog.
 *
 * <p>Đây là bản port của {@code frontend/src/modules/attendance/rules/ruleFieldMeta.ts}
 * về backend, để trợ lý ảo tự render câu trả lời từ giá trị đang áp dụng mà KHÔNG lộ
 * JSON thô ra người dùng. Backend là nguồn sự thật cho câu trả lời của trợ lý; bảng
 * nhãn ở frontend vẫn giữ nguyên cho form HR (nhãn form ≠ nhãn câu trả lời).</p>
 *
 * <p>Field chưa khai báo sẽ được suy luận từ tên + giá trị ({@link #inferFieldMeta}).</p>
 */
public final class AssistantRuleLabels {

    private AssistantRuleLabels() { }

    /** Kiểu hiển thị — quyết định cách format giá trị. */
    public enum FieldType { BOOL, NUMBER, TIME, MONTHDAY, TEXT, SELECT, TAGS }

    public record Option(String value, String label) { }

    public record FieldMeta(String label, String unit, FieldType type, List<Option> options) { }

    private static final Map<String, Map<String, FieldMeta>> FIELD_META = new LinkedHashMap<>();

    // ── helpers đăng ký ──────────────────────────────────────────────────────

    private static void put(String ruleKey, String field, String label, String unit, FieldType type) {
        FIELD_META.computeIfAbsent(ruleKey, k -> new LinkedHashMap<>())
                .put(field, new FieldMeta(label, unit, type, null));
    }

    private static void putSelect(String ruleKey, String field, String label, Option... opts) {
        FIELD_META.computeIfAbsent(ruleKey, k -> new LinkedHashMap<>())
                .put(field, new FieldMeta(label, null, FieldType.SELECT, List.of(opts)));
    }

    static {
        // ── Đơn từ ──────────────────────────────────────────────────────────
        put("late_early", "max_count", "Số lần đi muộn tối đa", "lần/tháng", FieldType.NUMBER);
        put("late_early", "max_minutes", "Mức muộn tối đa được tạo đơn", "phút", FieldType.NUMBER);
        put("late_early", "submit_within_days", "Hạn nộp đơn", "ngày", FieldType.NUMBER);

        put("makeup", "max_count", "Số lần bổ sung tối đa", "lần/tháng", FieldType.NUMBER);
        put("makeup", "deadline_working_days", "Hạn nộp bổ sung", "ngày làm việc", FieldType.NUMBER);

        put("wfh", "max_count", "Số ngày WFH tối đa", "ngày/tuần", FieldType.NUMBER);
        put("wfh", "submit_within_days", "Hạn nộp đơn WFH", "ngày", FieldType.NUMBER);

        put("hr_approval", "teams", "Nhóm có bước HR duyệt thêm", null, FieldType.TAGS);
        put("hr_approval", "request_types", "Loại đơn phải qua HR", null, FieldType.TAGS);

        put("approval_flow", "sla_hours", "Hạn xử lý đơn", "giờ", FieldType.NUMBER);
        put("approval_flow", "default_steps", "Các bước duyệt", null, FieldType.TEXT);
        put("approval_flow", "allow_withdraw", "Cho phép rút đơn", null, FieldType.BOOL);
        put("approval_flow", "allow_self_approval", "Cho phép quản lý tự duyệt đơn của mình", null, FieldType.BOOL);
        putSelect("approval_flow", "self_approval_min_role", "Vai trò tối thiểu được tự duyệt",
                new Option("MANAGER", "Manager trở lên"),
                new Option("EXECUTIVE", "Executive trở lên"),
                new Option("HR_MANAGER", "Trưởng/phó phòng Nhân sự trở lên"),
                new Option("ADMIN", "Chỉ Admin"));
        putSelect("approval_flow", "self_approval_scope", "Phạm vi tự duyệt",
                new Option("NO_MANAGER", "Chỉ khi không có quản lý trực tiếp hợp lệ"),
                new Option("ALWAYS", "Mọi lúc"));

        // ── Chấm công & bảng công ───────────────────────────────────────────
        put("attendance_security", "require_internal_network", "Bắt buộc Wi-Fi/IP công ty", null, FieldType.BOOL);
        put("attendance_security", "office_ip_prefixes", "Dải IP công ty", null, FieldType.TEXT);
        put("attendance_security", "office_wifi_keywords", "Tên/BSSID Wi-Fi công ty", null, FieldType.TEXT);
        put("attendance_security", "require_geofence", "Bắt buộc trong vùng GPS", null, FieldType.BOOL);
        put("attendance_security", "office_lat", "Vĩ độ văn phòng (latitude)", null, FieldType.NUMBER);
        put("attendance_security", "office_lng", "Kinh độ văn phòng (longitude)", null, FieldType.NUMBER);
        put("attendance_security", "geofence_radius_m", "Bán kính vùng chấm công", "m", FieldType.NUMBER);
        put("attendance_security", "gps_accuracy_tolerance_m", "Sai số GPS cho phép", "m", FieldType.NUMBER);
        put("attendance_security", "max_devices", "Số thiết bị tối đa / người", "thiết bị", FieldType.NUMBER);
        put("attendance_security", "require_face_verification", "Bắt buộc xác thực khuôn mặt", null, FieldType.BOOL);
        put("attendance_security", "face_match_threshold", "Ngưỡng khớp khuôn mặt", "%", FieldType.NUMBER);
        put("attendance_security", "face_max_attempts", "Số lần thử khuôn mặt", "lần", FieldType.NUMBER);

        put("payroll_period", "publish_day", "Ngày công bố bảng công", "ngày trong tháng", FieldType.NUMBER);
        put("payroll_period", "close_day", "Ngày chốt kỳ tháng trước", "ngày", FieldType.NUMBER);
        put("payroll_period", "lock_delay_days", "Tự khoá bảng công sau khi chốt", "ngày", FieldType.NUMBER);
        put("payroll_period", "dispute_window_days", "Hạn khiếu nại sau khi chốt", "ngày", FieldType.NUMBER);
        put("payroll_period", "allow_adjust_after_lock", "Cho phép điều chỉnh sau khi khoá", null, FieldType.BOOL);

        // ── Nghỉ phép ───────────────────────────────────────────────────────
        put("leave_type_defaults", "submit_within_days", "Hạn nộp đơn", "ngày", FieldType.NUMBER);

        put("leave_request", "max_advance_days", "Số ngày được xin trước tối đa", "ngày", FieldType.NUMBER);

        put("leave_accrual", "base_days_per_year", "Phép chuẩn mỗi năm", "ngày", FieldType.NUMBER);
        put("leave_accrual", "accrual_on", "Cộng phép vào ngày", "trong tháng", FieldType.NUMBER);

        put("leave_seniority", "interval_years", "Mốc thâm niên", "năm/lần", FieldType.NUMBER);
        put("leave_seniority", "days_per_interval", "Phép thâm niên mỗi mốc", "ngày", FieldType.NUMBER);

        put("leave_position_bonus", "manager_bonus_days", "Phép thêm cho quản lý", "ngày", FieldType.NUMBER);
        put("leave_position_bonus", "position_bonus_days", "Phép thêm theo chức vụ", "ngày", FieldType.NUMBER);

        put("leave_carryover", "keep_all_until", "Giữ đủ phép tồn đến", null, FieldType.MONTHDAY);
        put("leave_carryover", "max_keep_from", "Bắt đầu giới hạn phép tồn từ", null, FieldType.MONTHDAY);
        put("leave_carryover", "max_keep_days", "Số ngày tồn được giữ tối đa", "ngày", FieldType.NUMBER);
        put("leave_carryover", "expire_from", "Phép tồn hết hiệu lực từ", null, FieldType.MONTHDAY);
        put("leave_carryover", "prioritize_carryover", "Ưu tiên trừ phép tồn trước", null, FieldType.BOOL);

        // ── Dùng chung & thông báo ──────────────────────────────────────────
        put("notification", "max_push_per_day", "Số push tối đa mỗi ngày", "push/ngày", FieldType.NUMBER);
        put("notification", "manager_max_push_per_day", "Số push tối đa mỗi ngày (quản lý)", "push/ngày", FieldType.NUMBER);
        put("notification", "quiet_hours_start", "Bắt đầu giờ yên tĩnh", null, FieldType.TIME);
        put("notification", "quiet_hours_end", "Kết thúc giờ yên tĩnh", null, FieldType.TIME);
        put("notification", "dedupe_window_hours", "Gộp thông báo trùng trong", "giờ", FieldType.NUMBER);
    }

    /** Nhãn của một field; chưa khai báo → suy luận từ tên + giá trị. */
    public static FieldMeta fieldMeta(String ruleKey, String field, Object value) {
        Map<String, FieldMeta> byRule = FIELD_META.get(ruleKey);
        FieldMeta declared = byRule == null ? null : byRule.get(field);
        return declared != null ? declared : inferFieldMeta(field, value);
    }

    /** "max_keep_days" → "Max keep days" — chỉ dùng khi field chưa có nhãn khai báo. */
    static String humanizeFieldKey(String key) {
        if (key == null || key.isEmpty()) return "";
        String spaced = key.replace('_', ' ');
        return spaced.substring(0, 1).toUpperCase(Locale.ROOT) + spaced.substring(1);
    }

    static FieldMeta inferFieldMeta(String field, Object value) {
        String label = humanizeFieldKey(field);
        if (value instanceof Boolean) {
            return new FieldMeta(label, null, FieldType.BOOL, null);
        }
        if (value instanceof Number) {
            if (field.endsWith("_days") || field.endsWith("_day")) return new FieldMeta(label, "ngày", FieldType.NUMBER, null);
            if (field.endsWith("_hours")) return new FieldMeta(label, "giờ", FieldType.NUMBER, null);
            if (field.endsWith("_minutes")) return new FieldMeta(label, "phút", FieldType.NUMBER, null);
            if (field.endsWith("_m")) return new FieldMeta(label, "m", FieldType.NUMBER, null);
            return new FieldMeta(label, null, FieldType.NUMBER, null);
        }
        if (value instanceof List<?>) {
            return new FieldMeta(label, null, FieldType.TAGS, null);
        }
        if (value instanceof String s) {
            if (s.matches("\\d{2}:\\d{2}")) return new FieldMeta(label, null, FieldType.TIME, null);
            if (s.matches("\\d{2}-\\d{2}")) return new FieldMeta(label, null, FieldType.MONTHDAY, null);
        }
        return new FieldMeta(label, null, FieldType.TEXT, null);
    }
}
