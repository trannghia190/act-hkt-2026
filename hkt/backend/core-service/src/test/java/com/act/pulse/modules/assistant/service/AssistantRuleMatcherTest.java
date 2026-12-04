package com.act.pulse.modules.assistant.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Khớp câu hỏi quy chế → rule_key deterministic (không LLM). */
class AssistantRuleMatcherTest {

    private final AssistantRuleMatcher matcher = new AssistantRuleMatcher();

    @Test
    void wfhQuestionMapsToWfhRule() {
        AssistantRuleMatcher.Match m = matcher.match("một tuần có mấy ngày wfh");
        assertTrue(m.matched());
        assertTrue(m.ruleKeys().contains("wfh"), "phải khớp rule wfh: " + m.ruleKeys());
    }

    @Test
    void makeupQuestionMapsToMakeupRule() {
        AssistantRuleMatcher.Match m = matcher.match("hạn mức bổ sung chấm công mỗi tháng");
        assertTrue(m.ruleKeys().contains("makeup"), "phải khớp makeup: " + m.ruleKeys());
    }

    @Test
    void sickLeaveQuestionMapsToLeaveTypeS() {
        AssistantRuleMatcher.Match m = matcher.match("quy định nghỉ ốm như thế nào");
        assertTrue(m.leaveTypeCodes().contains("S"), "phải nhận loại nghỉ ốm: " + m.leaveTypeCodes());
        assertTrue(m.ruleKeys().contains("leave_type_defaults"));
    }

    @Test
    void geofenceQuestionMapsToAttendanceSecurity() {
        AssistantRuleMatcher.Match m = matcher.match("bán kính chấm công là bao nhiêu");
        assertTrue(m.ruleKeys().contains("attendance_security"), "phải khớp attendance_security: " + m.ruleKeys());
    }

    @Test
    void carryoverAndSeniority() {
        assertTrue(matcher.match("phép tồn giữ được đến bao giờ").ruleKeys().contains("leave_carryover"));
        assertTrue(matcher.match("thâm niên được cộng mấy ngày phép").ruleKeys().contains("leave_seniority"));
    }

    @Test
    void approvalAndNotification() {
        assertTrue(matcher.match("luồng duyệt đơn thế nào").ruleKeys().contains("approval_flow"));
        assertTrue(matcher.match("thông báo push tối đa mấy lần").ruleKeys().contains("notification"));
    }

    @Test
    void genericLeavePolicyMapsToLeaveRules() {
        AssistantRuleMatcher.Match m = matcher.match("quy định nghỉ phép");
        assertTrue(m.matched());
        assertTrue(m.ruleKeys().contains("leave_type_defaults"), "phải khớp nhóm nghỉ phép: " + m.ruleKeys());
    }

    @Test
    void aggregatePolicyQuestionReturnsMultipleAttendanceRules() {
        AssistantRuleMatcher.Match m = matcher.match("tổng hợp các quy định về chấm công");
        assertTrue(m.ruleKeys().containsAll(List.of("attendance_security", "payroll_period", "late_early", "makeup")),
                "phải trả nhóm rule chấm công: " + m.ruleKeys());
    }

    @Test
    void aggregateAllPolicyQuestionReturnsAllRules() {
        AssistantRuleMatcher.Match m = matcher.match("liệt kê toàn bộ quy định của công ty");
        assertTrue(m.ruleKeys().size() >= 10, "phải trả toàn bộ rule: " + m.ruleKeys());
    }

    @Test
    void unrelatedQuestionDoesNotMatch() {
        AssistantRuleMatcher.Match m = matcher.match("thời tiết hôm nay thế nào");
        assertFalse(m.matched(), "câu ngoài phạm vi không được khớp: " + m.ruleKeys() + m.leaveTypeCodes());
    }

    @Test
    void thinkingChitChatDoesNotMatchLeaveRules() {
        // "nghĩ" (think) không được nhầm với "nghỉ" (leave) của nhóm nghỉ phép chung.
        AssistantRuleMatcher.Match m = matcher.match("tôi nghĩ hôm nay trời đẹp");
        assertFalse(m.matched(), "câu tán gẫu không được khớp: " + m.ruleKeys() + m.leaveTypeCodes());
    }

    @Test
    void payrollQuestionUsesCloseDayWindow() {
        AssistantRuleMatcher.Match m = matcher.match("khiếu nại bảng công trong mấy ngày");
        assertTrue(m.ruleKeys().contains("payroll_period"), "phải khớp payroll_period: " + m.ruleKeys());
    }
}
