package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.assistant.dto.AssistantParseResponse;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Chuẩn hoá output LLM: rule_key phải lọc theo allowlist 14 rule (dedupe, tối đa 3);
 * loại nghỉ phải hợp lệ theo bảng leave_types đang active thay vì allowlist cứng.
 */
class AssistantLlmServiceTest {

    private final LeaveTypeRepository leaveTypeRepository = mock(LeaveTypeRepository.class);
    private final AssistantLlmService service = new AssistantLlmService(
            new ObjectMapper(), mock(AssistantLlmConfigService.class), leaveTypeRepository);

    private AssistantParseResponse normalize(String raw) throws Exception {
        Method m = AssistantLlmService.class.getDeclaredMethod("normalize", String.class, LocalDate.class);
        m.setAccessible(true);
        return (AssistantParseResponse) m.invoke(service, raw, LocalDate.of(2026, 12, 4));
    }

    @Test
    void systemPromptIncludesDateLeaveCodesAndPolicyIntent() throws Exception {
        Method m = AssistantLlmService.class.getDeclaredMethod("buildSystemPrompt", LocalDate.class, String.class);
        m.setAccessible(true);
        String prompt = (String) m.invoke(service, LocalDate.of(2026, 12, 4), "AL, S, RO");
        assertTrue(prompt.contains("2026-12-04"), "prompt phải có ngày hôm nay");
        assertTrue(prompt.contains("AL, S, RO"), "prompt phải có mã loại nghỉ đang active");
        assertTrue(prompt.contains("POLICY_RULES"), "prompt phải có intent POLICY_RULES");
    }

    @Test
    void ruleKeysAreFilteredDedupedAndCapped() throws Exception {
        AssistantParseResponse r = normalize(
                "{\"ruleKeys\":[\"wfh\",\"bogus\",\"wfh\",\"late_early\",\"makeup\",\"notification\"]}");
        assertEquals("POLICY_RULES", r.getIntent());
        assertEquals(3, r.getRuleKeys().size(), "tối đa 3 rule: " + r.getRuleKeys());
        assertTrue(r.getRuleKeys().contains("wfh"));
        assertTrue(!r.getRuleKeys().contains("bogus"), "rule ngoài allowlist phải bị loại");
        // wfh chỉ xuất hiện 1 lần.
        assertEquals(1, r.getRuleKeys().stream().filter("wfh"::equals).count());
    }

    @Test
    void validActiveLeaveTypeIsKept() throws Exception {
        when(leaveTypeRepository.findByCode("RO")).thenReturn(Optional.of(
                LeaveType.builder().code("RO").name("Nghỉ bù").isActive(true).build()));
        AssistantParseResponse r = normalize(
                "{\"intent\":\"LEAVE\",\"leave\":{\"startDate\":\"2026-12-05\",\"endDate\":\"2026-12-05\",\"leaveType\":\"RO\"}}");
        assertEquals("LEAVE", r.getIntent());
        assertEquals("RO", r.getLeave().getLeaveType());
    }

    @Test
    void unknownLeaveTypeFallsBackToAnnual() throws Exception {
        when(leaveTypeRepository.findByCode("ZZ")).thenReturn(Optional.empty());
        AssistantParseResponse r = normalize(
                "{\"intent\":\"LEAVE\",\"leave\":{\"startDate\":\"2026-12-05\",\"endDate\":\"2026-12-05\",\"leaveType\":\"ZZ\"}}");
        assertEquals("AL", r.getLeave().getLeaveType());
        assertNull(r.getRuleKeys());
    }
}
