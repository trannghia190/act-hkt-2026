package com.act.pulse.modules.assistant.service;

import com.act.pulse.modules.attendance.controller.BusinessGapController;
import com.act.pulse.modules.attendance.controller.LeaveController;
import com.act.pulse.modules.attendance.controller.RequestController;
import com.act.pulse.modules.attendance.repository.HolidayRepository;
import com.act.pulse.modules.attendance.repository.RequestRepository;
import com.act.pulse.modules.attendance.service.AttendanceService;
import com.act.pulse.modules.auth.controller.OrgStructureController;
import com.act.pulse.modules.auth.controller.TodoController;
import com.act.pulse.modules.okr.controller.OKRController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Catalog tool read-only: đủ tool, chặn tham số sai, và uỷ quyền policy đúng. */
class AssistantToolServiceTest {

    private final AssistantPolicyService policyService = mock(AssistantPolicyService.class);
    private final AssistantToolService service = new AssistantToolService(
            mock(LeaveController.class),
            mock(RequestController.class),
            mock(BusinessGapController.class),
            mock(AttendanceService.class),
            mock(RequestRepository.class),
            mock(TodoController.class),
            mock(OrgStructureController.class),
            mock(OKRController.class),
            mock(HolidayRepository.class),
            policyService,
            new ObjectMapper());

    @Test
    void exposesReadOnlyTools() {
        service.init();
        List<Map<String, Object>> tools = service.openAiTools();
        assertEquals(16, tools.size());
        List<String> names = tools.stream()
                .map(t -> String.valueOf(((Map<?, ?>) t.get("function")).get("name")))
                .toList();
        assertTrue(names.containsAll(List.of("my_balance", "my_quota", "my_requests", "my_timesheet",
                "my_shift", "today_status", "leave_types", "policy", "rules_summary",
                "team_schedule", "todo_inbox", "holidays", "notifications",
                "okr_my", "okr_team_review", "okr_hr_summary")));
    }

    @Test
    void hrOnlyToolIsRejectedForEmployeeRole() {
        service.init();
        String r = service.execute(null, "EMPLOYEE", "okr_hr_summary", "{}");
        assertTrue(r.startsWith("ERROR") && r.contains("quyền"), r);
    }

    @Test
    void unknownToolIsRejected() {
        service.init();
        String r = service.execute(null, "EMPLOYEE", "delete_everything", "{}");
        assertTrue(r.startsWith("ERROR"), r);
    }

    @Test
    void invalidMonthIsRejectedBeforeTouchingService() {
        service.init();
        String r = service.execute(null, "EMPLOYEE", "my_timesheet", "{\"month\":\"12-2026\"}");
        assertTrue(r.startsWith("ERROR") && r.contains("YYYY-MM"), r);
    }

    @Test
    void policyToolDelegatesToGroundedLookup() {
        service.init();
        when(policyService.lookup("quy định nghỉ ốm"))
                .thenReturn(Map.of("matched", true, "answer", "Nghỉ ốm — cần giấy tờ"));
        String r = service.execute(null, "EMPLOYEE", "policy", "{\"query\":\"quy định nghỉ ốm\"}");
        assertTrue(r.contains("Nghỉ ốm"), r);
        assertTrue(r.contains("\"matched\":true"), r);
    }
}
