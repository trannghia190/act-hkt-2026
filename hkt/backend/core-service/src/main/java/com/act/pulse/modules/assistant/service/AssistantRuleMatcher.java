package com.act.pulse.modules.assistant.service;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Khớp câu hỏi quy chế với các rule trong catalog — DETERMINISTIC, chạy trước LLM.
 *
 * <p>Thay cho cách so trùng token cũ (chọn 1 rule, hay khớp nhầm), matcher này dùng
 * bảng chủ đề → rule_key tường minh. Khớp được câu phổ biến mà không cần LLM; câu lạ
 * rơi xuống fallback LLM (chỉ được chọn rule_key trong allowlist 14 rule).</p>
 *
 * <p>Thứ tự kiểm tra: loại nghỉ cụ thể → đơn từ → chấm công → nghỉ phép chung. Càng
 * đặc thù càng đứng trước để không bị chủ đề rộng "nuốt" mất.</p>
 */
@Component
public class AssistantRuleMatcher {

    /** Kết quả khớp: các rule cần đọc + các mã loại nghỉ cần mô tả (nếu có). */
    public record Match(List<String> ruleKeys, List<String> leaveTypeCodes) {
        public boolean matched() {
            return !ruleKeys.isEmpty() || !leaveTypeCodes.isEmpty();
        }
    }

    private static final List<String> LEAVE_RULE_KEYS = List.of("leave_type_defaults", "leave_request");

    /** Toàn bộ 14 rule đang sống — dùng cho câu "tổng hợp/liệt kê toàn bộ quy định". */
    public static final List<String> ALL_RULE_KEYS = List.of(
            "late_early", "makeup", "wfh", "hr_approval", "approval_flow",
            "attendance_security", "payroll_period",
            "leave_type_defaults", "leave_request", "leave_accrual",
            "leave_seniority", "leave_position_bonus", "leave_carryover",
            "notification");

    public Match match(String query) {
        String t = normalize(query);
        if (t.isEmpty()) {
            return new Match(List.of(), List.of());
        }

        // "tổng hợp / liệt kê / tất cả … quy định" → trả nhiều rule để tổng hợp, không bị
        // nhánh chủ đề hẹp nuốt mất. Riêng "chấm công" → nhóm rule chấm công & kỳ công.
        if (has(t, "tong hop|liet ke|tat ca|toan bo") && has(t, "quy dinh|quy che|noi quy")) {
            if (has(t, "cham cong")) {
                return new Match(List.of("attendance_security", "payroll_period", "late_early", "makeup"),
                        List.of());
            }
            return new Match(ALL_RULE_KEYS, List.of());
        }

        Set<String> rules = new LinkedHashSet<>();
        Set<String> codes = new LinkedHashSet<>();

        // 1) Loại nghỉ cụ thể — càng cụ thể càng ưu tiên.
        if (has(t, "nghi om|benh|sick|om dau")) codes.add("S");
        if (has(t, "vo sinh|nghi khi co vo")) codes.add("PL");
        if (has(t, "thai san")) codes.add("ML");
        if (has(t, "nghi khong luong|khong huong luong")) codes.add("UP");
        if (has(t, "hieu hi")) codes.add("HIEU");
        if (has(t, "tang gia|tang le")) codes.add("TANG");
        if (has(t, "nghi bu|nghi den bu")) codes.add("RO");
        if (has(t, "viec rieng")) codes.add("CL");
        if (has(t, "nghi le|le tet|le, tet|nghi le tet")) codes.add("NL");
        if (has(t, "phep nam|nghi phep|nghi co phep")) codes.add("AL");

        // Có loại nghỉ cụ thể → kèm 2 rule mô tả hạn nộp/điều kiện xin nghỉ.
        if (!codes.isEmpty()) {
            rules.addAll(LEAVE_RULE_KEYS);
        }

        // 2) Đơn từ theo loại.
        if (has(t, "\\bwfh\\b|lam viec tu xa|tu xa|remote|work from home|lam o nha|o nha")) {
            rules.add("wfh");
        }
        if (has(t, "di muon|ve som|tre gio|\\blate\\b|muon viec|di tre")) {
            rules.add("late_early");
        }
        if (has(t, "bo sung cham cong|bo sung cong|quen cham cong|cham cong bu|cham cong thieu")) {
            rules.add("makeup");
        }

        // 3) Chấm công & kỳ công.
        if (has(t, "ban kinh|geofence|\\bgps\\b|khuon mat|wifi|mang noi bo|thiet bi cham cong|"
                + "quy dinh cham cong|cham cong hop le|cham cong o xa")) {
            rules.add("attendance_security");
        }
        if (has(t, "khieng nai|khieu nai|ky cong|chot cong|cong bo bang cong|bang cong thang")) {
            rules.add("payroll_period");
        }

        // 4) Nghỉ phép nâng cao.
        if (has(t, "phep ton|ton phep|phep chuyen|chuyen phep")) rules.add("leave_carryover");
        if (has(t, "tham nien")) rules.add("leave_seniority");
        if (has(t, "phep chuc vu|thuong phep|phep quan ly|bonus phep")) rules.add("leave_position_bonus");

        // 5) Dùng chung.
        if (has(t, "thong bao|\\bpush\\b|nhac viec")) rules.add("notification");
        if (has(t, "luong duyet|phe duyet|tu duyet|buoc duyet|hr duyet")) {
            rules.add("approval_flow");
            rules.add("hr_approval");
        }

        // 6) Nghỉ phép chung (cách cộng phép, hạn nộp) — chỉ khi chưa khớp gì đặc thù.
        if (rules.isEmpty() && codes.isEmpty()
                && has(t, "quy dinh nghi|noi quy|quy che|cong phep|han nop don|nghi phep|phep nam")) {
            rules.add("leave_type_defaults");
            rules.add("leave_accrual");
            rules.add("leave_request");
        }

        return new Match(List.copyOf(rules), List.copyOf(codes));
    }

    private static boolean has(String t, String regex) {
        return t.matches("(?s).*(" + regex + ").*");
    }

    /** Bỏ dấu tiếng Việt + hạ chữ thường để so khớp bền (có dấu / không dấu đều khớp). */
    static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        n = n.replaceAll("\\p{M}+", "");
        n = n.replace('đ', 'd').replace('Đ', 'D');
        return n.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
