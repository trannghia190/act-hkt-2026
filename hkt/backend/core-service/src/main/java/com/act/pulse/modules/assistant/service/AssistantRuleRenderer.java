package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.assistant.service.AssistantRuleLabels.FieldMeta;
import com.act.pulse.modules.assistant.service.AssistantRuleLabels.FieldType;
import com.act.pulse.modules.attendance.entity.Rule;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Render một rule catalog thành câu trả lời tiếng Việt + danh sách field có nhãn.
 *
 * <p>Mục tiêu: trợ lý ảo KHÔNG BAO GIỜ trả JSON thô. Mọi giá trị đọc trực tiếp từ
 * {@code current_value} đang áp dụng của rule — grounded tuyệt đối, không bịa số.
 * Câu mẫu dùng placeholder {@code {field}} và được điền bằng giá trị LIVE, nên khi HR
 * đổi cấu hình thì câu trả lời đổi theo.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantRuleRenderer {

    private final ObjectMapper objectMapper;

    /** Một field đã render: nhãn + giá trị (kèm đơn vị) để hiển thị. */
    public record FieldView(String key, String label, String value, String unit) { }

    /** Kết quả render một rule. */
    public record RenderedRule(String ruleKey, String title, String answer, List<FieldView> fields) { }

    /**
     * Câu mẫu có placeholder {field}. Cố ý đặt đơn vị bằng chữ trong câu ("ngày mỗi tuần")
     * nên placeholder chỉ chèn con số, không kèm unit.
     */
    private static final Map<String, String> TEMPLATES = new LinkedHashMap<>();

    /** Mã loại đơn → nhãn đọc được khi hiển thị trong câu (VD bước HR duyệt). */
    private static final Map<String, String> REQUEST_TYPE_LABELS = Map.of(
            "LATE_EARLY", "đi muộn/về sớm",
            "ADJUST", "bổ sung chấm công",
            "WFH", "WFH",
            "LEAVE", "nghỉ phép");

    static {
        TEMPLATES.put("late_early",
                "Bạn được tạo đơn đi muộn/về sớm tối đa {max_count} lần mỗi tháng, mỗi lần tối đa "
                        + "{max_minutes} phút. Đơn phải gửi trong vòng {submit_within_days} ngày kể từ ngày đi muộn/về sớm.");
        TEMPLATES.put("makeup",
                "Đơn bổ sung chấm công tối đa {max_count} lần mỗi tháng và phải gửi trong vòng "
                        + "{deadline_working_days} ngày làm việc kể từ ngày bạn quên chấm công.");
        TEMPLATES.put("wfh",
                "Bạn được đăng ký WFH tối đa {max_count} ngày mỗi tuần; đơn phải gửi trong vòng {submit_within_days} ngày.");
        TEMPLATES.put("hr_approval",
                "Đơn {request_types} của nhóm {teams} phải qua bước HR duyệt thêm.");
        TEMPLATES.put("approval_flow",
                "Đơn được quản lý trực tiếp duyệt; hạn xử lý mặc định {sla_hours} giờ.");
        TEMPLATES.put("attendance_security",
                "Chấm công hợp lệ khi ở trong bán kính {geofence_radius_m}m quanh văn phòng, dùng đúng mạng/thiết bị "
                        + "đã đăng ký (tối đa {max_devices} thiết bị) và khớp khuôn mặt ≥ {face_match_threshold}%.");
        TEMPLATES.put("payroll_period",
                "Bảng công tháng trước được chốt vào ngày {close_day} tháng sau; bạn có {dispute_window_days} ngày để "
                        + "khiếu nại và bảng công tự khoá sau {lock_delay_days} ngày.");
        TEMPLATES.put("leave_type_defaults",
                "Đơn nghỉ phải được gửi trong vòng {submit_within_days} ngày kể từ ngày nghỉ.");
        TEMPLATES.put("leave_request",
                "Bạn được xin nghỉ trước tối đa {max_advance_days} ngày.");
        TEMPLATES.put("leave_accrual",
                "Mỗi năm bạn được {base_days_per_year} ngày phép, cộng dần vào ngày {accrual_on} hàng tháng.");
        TEMPLATES.put("leave_seniority",
                "Cứ mỗi {interval_years} năm làm việc bạn được cộng thêm {days_per_interval} ngày phép thâm niên.");
        TEMPLATES.put("leave_position_bonus",
                "Quản lý được cộng thêm {manager_bonus_days} ngày phép/năm; phép theo chức vụ thêm {position_bonus_days} ngày.");
        TEMPLATES.put("leave_carryover",
                "Trước {keep_all_until} giữ toàn bộ phép tồn; từ {max_keep_from} chỉ giữ tối đa {max_keep_days} ngày; "
                        + "từ {expire_from} phần phép tồn còn lại bị xoá.");
        TEMPLATES.put("notification",
                "Bạn nhận tối đa {max_push_per_day} thông báo đẩy mỗi ngày; không nhắc trong giờ yên tĩnh "
                        + "{quiet_hours_start}–{quiet_hours_end}.");
    }

    public RenderedRule render(Rule rule) {
        if (rule == null) {
            return new RenderedRule(null, "", "", List.of());
        }
        Map<String, Object> values = parseValues(rule.getCurrentValue());
        List<FieldView> fields = new ArrayList<>();
        for (Map.Entry<String, Object> e : values.entrySet()) {
            FieldMeta meta = AssistantRuleLabels.fieldMeta(rule.getRuleKey(), e.getKey(), e.getValue());
            fields.add(new FieldView(e.getKey(), meta.label(), fieldText(meta, e.getValue()), meta.unit()));
        }
        String answer = renderAnswer(rule, values);
        return new RenderedRule(rule.getRuleKey(), safe(rule.getName()), answer, fields);
    }

    private String renderAnswer(Rule rule, Map<String, Object> values) {
        String template = TEMPLATES.get(rule.getRuleKey());
        if (template != null) {
            return fill(template, values);
        }
        // Fallback: mô tả + các field có nhãn (vẫn không lộ JSON thô).
        StringBuilder sb = new StringBuilder();
        String name = safe(rule.getName());
        String desc = safe(rule.getDescription());
        if (!name.isEmpty()) sb.append(name);
        if (!desc.isEmpty()) sb.append(name.isEmpty() ? "" : " — ").append(desc);
        if (!values.isEmpty()) {
            sb.append(sb.length() > 0 ? " Hiện tại: " : "Hiện tại: ");
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Object> e : values.entrySet()) {
                FieldMeta meta = AssistantRuleLabels.fieldMeta(rule.getRuleKey(), e.getKey(), e.getValue());
                parts.add(meta.label() + ": " + fieldText(meta, e.getValue()));
            }
            sb.append(String.join("; ", parts)).append('.');
        }
        return sb.toString().trim();
    }

    /** Thay {field} bằng giá trị LIVE (không kèm unit); mảng nối dấu phẩy. */
    private String fill(String template, Map<String, Object> values) {
        String out = template;
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String token = "{" + e.getKey() + "}";
            if (out.contains(token)) {
                out = out.replace(token, scalarText(e.getKey(), e.getValue()));
            }
        }
        // Placeholder còn sót (field bị HR xoá) → bỏ token rỗng cho gọn câu.
        return out.replaceAll("\\{[a-zA-Z0-9_]+}", "").replaceAll("\\s{2,}", " ").trim();
    }

    // ── format giá trị ───────────────────────────────────────────────────────

    private String fieldText(FieldMeta meta, Object value) {
        if (value == null) return "—";
        if (value instanceof Boolean b) return b ? "Bật" : "Tắt";
        if (meta.type() == FieldType.SELECT && meta.options() != null) {
            String v = String.valueOf(value);
            for (AssistantRuleLabels.Option o : meta.options()) {
                if (o.value().equals(v)) return o.label();
            }
            return v;
        }
        if (value instanceof List<?> list) {
            return joinList(meta.label(), list);
        }
        if (meta.type() == FieldType.MONTHDAY) {
            return prettyMonthDay(String.valueOf(value));
        }
        if (value instanceof Number n) {
            String text = numText(n);
            return meta.unit() != null && !meta.unit().isBlank() ? text + " " + meta.unit() : text;
        }
        String text = String.valueOf(value);
        return meta.unit() != null && !meta.unit().isBlank() ? text + " " + meta.unit() : text;
    }

    /** Giá trị để chèn vào câu mẫu — KHÔNG kèm unit (câu đã có đơn vị bằng chữ). */
    private String scalarText(String fieldKey, Object value) {
        if (value == null) return "";
        if (value instanceof Boolean b) return b ? "Bật" : "Tắt";
        if (value instanceof List<?> list) return joinList(null, list);
        if (value instanceof Number n) {
            FieldMeta meta = AssistantRuleLabels.inferFieldMeta(fieldKey, value);
            if (meta.type() == FieldType.MONTHDAY) return prettyMonthDay(numText(n));
            return numText(n);
        }
        String s = String.valueOf(value);
        if (s.matches("\\d{2}-\\d{2}")) return prettyMonthDay(s);
        return s;
    }

    private String joinList(String labelHint, List<?> list) {
        List<String> items = new ArrayList<>();
        for (Object o : list) {
            String s = String.valueOf(o);
            // Nhóm / loại đơn là mã kỹ thuật → đổi sang nhãn đọc được.
            items.add(REQUEST_TYPE_LABELS.getOrDefault(s, s));
        }
        return String.join(", ", items);
    }

    private static String numText(Number n) {
        try {
            BigDecimal bd = new BigDecimal(n.toString()).stripTrailingZeros();
            return bd.toPlainString();
        } catch (Exception e) {
            return String.valueOf(n);
        }
    }

    /** "04-01" (MM-DD) → "01/04". */
    static String prettyMonthDay(String s) {
        if (s == null) return "";
        String[] parts = s.split("-");
        if (parts.length == 2 && parts[0].matches("\\d{1,2}") && parts[1].matches("\\d{1,2}")) {
            return parts[1] + "/" + parts[0];
        }
        return s;
    }

    private Map<String, Object> parseValues(String currentValue) {
        if (currentValue == null || currentValue.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(currentValue, new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (Exception e) {
            log.warn("Không parse được current_value của rule: {}", e.getMessage());
            return Map.of();
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
