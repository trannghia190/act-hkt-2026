package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.auth.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Nhân viên thử việc: không được cộng phép năm cơ bản nhưng vẫn được tính phép thâm niên
 * (thời gian thử việc tính vào thâm niên).
 */
class LeaveAccrualProbationTest {

    private final RuleService ruleService = mock(RuleService.class);
    private final LeaveLedgerRepository ledgerRepository = mock(LeaveLedgerRepository.class);
    private final LeaveAccrualService service = new LeaveAccrualService(ledgerRepository, ruleService);

    @BeforeEach
    void stubRules() {
        when(ruleService.get("leave_accrual"))
                .thenReturn(Map.of("accrual_on", 15, "base_days_per_year", 12));
        when(ruleService.get("leave_seniority"))
                .thenReturn(Map.of("interval_years", 2, "days_per_interval", 1));
    }

    @Test
    void probation_getsNoBaseAnnualDays() {
        LocalDate joined = LocalDate.of(2024, 1, 15);

        Map<String, Object> official = service.preview(joined, "EMPLOYEE");
        Map<String, Object> probation = service.preview(joined, "EMPLOYEE", true);

        assertTrue(((BigDecimal) official.get("baseAccruedDays")).compareTo(BigDecimal.ZERO) > 0,
                "Chính thức phải có phép năm cơ bản tích lũy");
        assertEquals(0, ((BigDecimal) probation.get("baseAccruedDays")).compareTo(BigDecimal.ZERO),
                "Thử việc chưa được cộng phép năm cơ bản");
        assertTrue((Boolean) probation.get("probation"));
    }

    @Test
    void probation_stillEarnsSeniorityLeave() {
        // Hơn 2 năm làm việc → đã đạt ít nhất một mốc thâm niên.
        Map<String, Object> probation = service.preview(LocalDate.of(2020, 1, 15), "EMPLOYEE", true);

        assertTrue(((BigDecimal) probation.get("seniorityDays")).compareTo(BigDecimal.ZERO) > 0,
                "Thời gian thử việc vẫn được tính vào thâm niên");
    }

    @Test
    void backfill_probationSkipsBaseAccrualButGrantsSeniority() {
        UUID uid = UUID.randomUUID();
        User probation = user(uid, "PROBATION", LocalDate.now().minusYears(3));
        when(ledgerRepository.findByUserIdOrderByCreatedAtDesc(uid)).thenReturn(new ArrayList<>());

        int created = service.backfillForOnboarding(probation);

        assertTrue(created > 0, "Vẫn phải cộng phép thâm niên cho nhân viên thử việc");
        List<String> reasons = savedReasons();
        assertFalse(reasons.stream().anyMatch(r -> r.startsWith(LeaveAccrualService.MONTH_TAG)),
                "Thử việc không được ghi bút toán cộng phép tháng");
        assertTrue(reasons.stream().anyMatch(r -> r.contains(LeaveAccrualService.SENIORITY_TAG)),
                "Phép thâm niên vẫn được cộng");
    }

    @Test
    void backfill_officialGrantsRetroactiveMonthlyLeave() {
        UUID uid = UUID.randomUUID();
        User official = user(uid, "OFFICIAL", LocalDate.now().minusMonths(4));
        when(ledgerRepository.findByUserIdOrderByCreatedAtDesc(uid)).thenReturn(new ArrayList<>());

        service.backfillForOnboarding(official);

        List<String> reasons = savedReasons();
        assertTrue(reasons.stream().anyMatch(r -> r.startsWith(LeaveAccrualService.MONTH_TAG)),
                "Nhân viên chính thức được cộng bù các tháng phép đã đi qua");
    }

    @Test
    void convertedEmployee_getsProbationMonthsBackfilled() {
        // docs/02: phép trong thời gian thử việc được "khóa" và cộng khi chính thức hóa —
        // nên sau chuyển chính thức phải cộng bù các tháng kể từ ngày vào làm.
        UUID uid = UUID.randomUUID();
        User converted = user(uid, "OFFICIAL", LocalDate.now().minusMonths(4));
        converted.setOfficialDate(LocalDate.now());
        when(ledgerRepository.findByUserIdOrderByCreatedAtDesc(uid)).thenReturn(new ArrayList<>());

        service.backfillForOnboarding(converted);

        long monthGrants = savedReasons().stream()
                .filter(r -> r.startsWith(LeaveAccrualService.MONTH_TAG))
                .count();
        assertTrue(monthGrants >= 3, "Phải cộng bù các tháng kể từ ngày vào làm (gồm thời gian thử việc)");
    }

    private User user(UUID id, String employmentType, LocalDate hireDate) {
        User u = User.builder()
                .employeeCode("ACT001").fullName("Test").email("test@act.vn")
                .role("EMPLOYEE").status("ACTIVE")
                .hireDate(hireDate).joinedDate(hireDate)
                .employmentType(employmentType)
                .build();
        u.setId(id);
        return u;
    }

    private List<String> savedReasons() {
        ArgumentCaptor<LeaveLedgerEntry> captor = ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(ledgerRepository, atLeastOnce()).save(captor.capture());
        return captor.getAllValues().stream()
                .map(LeaveLedgerEntry::getReason)
                .filter(r -> r != null)
                .toList();
    }
}
