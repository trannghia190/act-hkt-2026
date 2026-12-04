package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.entity.Rule;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.attendance.repository.RuleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Tra quy chế grounded: trả lời đúng rule, KHÔNG lộ JSON thô, mô tả đúng loại nghỉ. */
class AssistantPolicyServiceTest {

    private final RuleRepository ruleRepository = mock(RuleRepository.class);
    private final LeaveTypeRepository leaveTypeRepository = mock(LeaveTypeRepository.class);
    private final AssistantRuleRenderer renderer = new AssistantRuleRenderer(new ObjectMapper());
    private final AssistantPolicyService service =
            new AssistantPolicyService(ruleRepository, leaveTypeRepository, new AssistantRuleMatcher(), renderer);

    @Test
    void wfhQuestionAnswersWithLiveValueAndNoRawJson() {
        Rule wfh = Rule.builder().ruleKey("wfh").name("Làm việc từ xa (WFH)")
                .description("Số ngày/tuần").currentValue("{\"max_count\":2,\"submit_within_days\":3}")
                .build();
        when(ruleRepository.findByRuleKey("wfh")).thenReturn(Optional.of(wfh));

        Map<String, Object> out = service.lookup("một tuần có mấy ngày wfh");
        assertEquals(Boolean.TRUE, out.get("matched"));
        String answer = String.valueOf(out.get("answer"));
        assertTrue(answer.contains("2 ngày"), "phải nêu 2 ngày/tuần: " + answer);
        assertFalse(answer.contains("{"), "KHÔNG lộ JSON thô: " + answer);
        assertFalse(answer.contains("max_count"), "KHÔNG lộ tên field kỹ thuật: " + answer);
    }

    @Test
    void sickLeaveQuestionDescribesLeaveType() {
        when(ruleRepository.findByRuleKey(anyString())).thenReturn(Optional.empty());
        LeaveType sick = LeaveType.builder().code("S").name("Nghỉ ốm")
                .defaultDays(BigDecimal.ZERO).requiresAttachment(true).isPaid(true)
                .deductsAnnualLeave(false).isActive(true).submitWithinDays(3).build();
        when(leaveTypeRepository.findByCode("S")).thenReturn(Optional.of(sick));

        Map<String, Object> out = service.lookup("quy định nghỉ ốm như thế nào");
        assertEquals(Boolean.TRUE, out.get("matched"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> leaveTypes = (List<Map<String, Object>>) out.get("leaveTypes");
        assertEquals(1, leaveTypes.size());
        assertEquals("S", leaveTypes.get(0).get("code"));
        String answer = String.valueOf(out.get("answer"));
        assertTrue(answer.contains("Nghỉ ốm"), "phải nêu tên loại nghỉ: " + answer);
        assertFalse(answer.contains("{"), "KHÔNG lộ JSON thô: " + answer);
    }

    @Test
    void unmatchedQuestionReturnsSuggestions() {
        Map<String, Object> out = service.lookup("thời tiết hôm nay thế nào");
        assertEquals(Boolean.FALSE, out.get("matched"));
        assertTrue(out.get("suggestions") instanceof List);
    }

    @Test
    void rendererKeepsArrayValuesReadable() {
        Rule hr = Rule.builder().ruleKey("hr_approval").name("Nhóm có bước HR duyệt thêm")
                .description("Chỉ một số đơn qua HR")
                .currentValue("{\"teams\":[\"CA\",\"Mobile\"],\"request_types\":[\"LATE_EARLY\",\"WFH\"]}")
                .build();
        AssistantRuleRenderer.RenderedRule rr = renderer.render(hr);
        assertFalse(rr.answer().contains("{"), "KHÔNG lộ JSON thô: " + rr.answer());
        assertTrue(rr.answer().contains("CA"), "mảng phải đọc được: " + rr.answer());
    }

    @Test
    void payrollTemplateUsesLiveCloseDayNotMissingPublishDay() {
        Rule payroll = Rule.builder().ruleKey("payroll_period").name("Kỳ công & khiếu nại")
                .description("...")
                .currentValue("{\"close_day\":1,\"dispute_window_days\":2,\"lock_delay_days\":0,\"allow_adjust_after_lock\":true}")
                .build();
        AssistantRuleRenderer.RenderedRule rr = renderer.render(payroll);
        assertFalse(rr.answer().contains("{"), "KHÔNG lộ placeholder/JSON: " + rr.answer());
        assertTrue(rr.answer().contains("ngày 1"), "phải nêu ngày chốt = 1: " + rr.answer());
        assertTrue(rr.answer().contains("2 ngày"), "phải nêu 2 ngày khiếu nại: " + rr.answer());
    }

    @Test
    void rendererFallbackForUnknownRuleHasNoRawJson() {
        Rule unknown = Rule.builder().ruleKey("unknown_rule").name("Quy định lạ")
                .description("Mô tả").currentValue("{\"so_ngay\":5}").build();
        AssistantRuleRenderer.RenderedRule rr = renderer.render(unknown);
        assertFalse(rr.answer().contains("{"), "KHÔNG lộ JSON thô: " + rr.answer());
        assertEquals(1, rr.fields().size());
    }
}
