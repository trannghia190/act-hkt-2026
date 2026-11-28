package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/** Bút toán đối soát ngày lễ phải được trừ khỏi "đã dùng", bút toán tay thì không. */
@ExtendWith(MockitoExtension.class)
class LeaveBalanceServiceTest {

    @Mock private LeaveTypeRepository leaveTypeRepository;
    @Mock private LeaveLedgerRepository leaveLedgerRepository;
    @Mock private UserRepository userRepository;
    @Mock private RuleService ruleService;
    @Mock private LeaveCarryService leaveCarryService;

    private LeaveBalanceService service;
    private final UUID userId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new LeaveBalanceService(leaveTypeRepository, leaveLedgerRepository,
                userRepository, ruleService, leaveCarryService);
        when(leaveTypeRepository.findAll()).thenReturn(List.of(
                LeaveType.builder().code("AL").name("Phép năm").deductsAnnualLeave(true).build(),
                LeaveType.builder().code("S").name("Nghỉ ốm").deductsAnnualLeave(false).build()));
        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        when(ruleService.get("leave_position_bonus")).thenReturn(Map.of());
        when(leaveCarryService.stateOf(anyList(), any())).thenReturn(emptyCarry());
        when(leaveCarryService.rule()).thenReturn(new LeaveCarryCalculator.Rule("01-01", "04-01", 0, true));
    }

    @Test
    void reconciliationAdjustmentReducesUsedDays() {
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-3.00"), "AL", requestId),
                entry("ADJUST", new BigDecimal("1.00"), "AL", requestId)));

        Map<String, Object> balance = service.balanceOf(userId);

        assertEquals(0, usedOf(balance, "AL").compareTo(new BigDecimal("2.00")));
        assertEquals(0, ((BigDecimal) balance.get("sickUsed")).compareTo(BigDecimal.ZERO));
    }

    @Test
    void manualAdjustmentDoesNotChangeUsedDays() {
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-2.00"), "AL", requestId),
                entry("ADJUST", new BigDecimal("5.00"), "AL", null)));

        Map<String, Object> balance = service.balanceOf(userId);

        assertEquals(0, usedOf(balance, "AL").compareTo(new BigDecimal("2.00")));
    }

    @Test
    void sickUsedAlsoReflectsReconciliationAdjustment() {
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("USED", new BigDecimal("-2.00"), "S", requestId),
                entry("ADJUST", new BigDecimal("0.50"), "S", requestId)));

        Map<String, Object> balance = service.balanceOf(userId);

        assertEquals(0, ((BigDecimal) balance.get("sickUsed")).compareTo(new BigDecimal("1.50")));
        assertEquals(0, usedOf(balance, "S").compareTo(new BigDecimal("1.50")));
    }

    private BigDecimal usedOf(Map<String, Object> balance, String code) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> byType = (List<Map<String, Object>>) balance.get("byType");
        return byType.stream()
                .filter(m -> code.equals(m.get("code")))
                .map(m -> (BigDecimal) m.get("used"))
                .findFirst().orElseThrow();
    }

    private LeaveLedgerEntry entry(String action, BigDecimal amount, String leaveType, UUID linkedRequest) {
        return LeaveLedgerEntry.builder()
                .userId(userId)
                .requestId(linkedRequest)
                .leaveType(leaveType)
                .action(action)
                .amount(amount)
                .effectiveDate(LocalDate.now())
                .reason("test")
                .build();
    }

    private LeaveCarryCalculator.Result emptyCarry() {
        return new LeaveCarryCalculator.Result(List.of(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, null, null, null);
    }
}
