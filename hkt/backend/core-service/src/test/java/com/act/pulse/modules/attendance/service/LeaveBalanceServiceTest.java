package com.act.pulse.modules.attendance.service;

import com.act.pulse.common.security.Roles;
import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.LeaveBalanceSnapshotRepository;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.LeaveTypeRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/** Bút toán đối soát ngày lễ phải được trừ khỏi "đã dùng", bút toán tay thì không. */
@ExtendWith(MockitoExtension.class)
class LeaveBalanceServiceTest {

    @Mock private LeaveTypeRepository leaveTypeRepository;
    @Mock private LeaveLedgerRepository leaveLedgerRepository;
    @Mock private RuleService ruleService;
    @Mock private LeaveCarryService leaveCarryService;
    @Mock private LeaveBalanceSnapshotRepository snapshotRepository;
    @Mock private UserRepository userRepository;

    private LeaveBalanceService service;
    private final UUID userId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new LeaveBalanceService(leaveTypeRepository, leaveLedgerRepository,
                ruleService, leaveCarryService, snapshotRepository, userRepository);
        when(leaveTypeRepository.findAll()).thenReturn(List.of(
                LeaveType.builder().code("AL").name("Phép năm").deductsAnnualLeave(true).build(),
                LeaveType.builder().code("S").name("Nghỉ ốm").deductsAnnualLeave(false).build()));
        when(ruleService.get("leave_position_bonus")).thenReturn(Map.of());
        when(leaveCarryService.stateOf(anyList(), any())).thenReturn(emptyCarry());
        when(leaveCarryService.rule()).thenReturn(new LeaveCarryCalculator.Rule("01-01", "04-01", 0, true));
        // Mặc định chưa có hồ sơ nhân viên -> không đọc được cờ quản lý -> không có phép chức vụ.
        // lenient: không phải test nào cũng chạm tới nhánh phép chức vụ.
        lenient().when(userRepository.findById(userId)).thenReturn(Optional.empty());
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

    @Test
    void snapshotIsOpeningBalanceAndLaterEntriesStillApply() {
        int year = LocalDate.now().getYear();
        LocalDateTime importedAt = LocalDateTime.now().minusDays(1);
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(
                LeaveBalanceSnapshot.builder()
                        .userId(userId).year(year)
                        .usedDays(new BigDecimal("5.00"))
                        .carriedDays(new BigDecimal("2.00"))
                        .totalRemainingDays(new BigDecimal("8.00"))
                        .importedAt(importedAt).build()));
        // Mốc cắt rơi vào đầu năm nên phép tồn nhập luôn hết hạn — kết quả không phụ
        // thuộc ngày chạy test.
        when(leaveCarryService.rule()).thenReturn(
                new LeaveCarryCalculator.Rule("01-01", "01-01", 0, true));

        // Dòng trước mốc nhập đã nằm trong snapshot nên không được cộng lại.
        LeaveLedgerEntry beforeImport = entry("USED", new BigDecimal("-3.00"), "AL", requestId);
        beforeImport.setCreatedAt(importedAt.minusDays(1));
        // Đơn nghỉ và điều chỉnh sau mốc nhập vẫn phải tiếp tục thay đổi số dư.
        LeaveLedgerEntry usedAfter = entry("USED", new BigDecimal("-1.00"), "AL", UUID.randomUUID());
        usedAfter.setCreatedAt(importedAt.plusHours(1));
        LeaveLedgerEntry adjustAfter = entry("ADJUST", new BigDecimal("1.00"), "AL", null);
        adjustAfter.setCreatedAt(importedAt.plusHours(2));

        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(List.of(beforeImport, usedAfter, adjustAfter));

        Map<String, Object> balance = service.balanceOf(userId);

        assertBig("6.00", balance.get("annualUsed"));
        assertBig("0.00", balance.get("carriedRemaining"));
        assertBig("2.00", balance.get("expiredCarry"));
        assertEquals("EXPIRED", balance.get("carryStatus"));
        assertBig("6.00", balance.get("annualRemaining"));
        assertBig("6.00", balance.get("remaining"));
        assertBig("12.00", balance.get("annualEntitlement"));
        assertBig("1.00", balance.get("adjust"));
        // Tổng hưởng theo công thức UI (granted + adjust − expiredCarry) phải bằng
        // quỹ phép năm cộng phần tồn còn hiệu lực, để trang phép hiển thị khớp.
        BigDecimal totalEntitlement = ((BigDecimal) balance.get("granted"))
                .add((BigDecimal) balance.get("adjust"))
                .subtract((BigDecimal) balance.get("expiredCarry"));
        assertBig("12.00", totalEntitlement);
        // Dải phân bổ lấy tổng từ số HR chốt: sổ chỉ còn bút toán sau lần nhập nên
        // nếu đọc GRANT trong sổ thì "Công chuẩn" sẽ về 0.
        assertBig("12.00", balance.get("baseAnnual"));
        assertBig("0.00", balance.get("positionBonus"));
        assertEquals(0, usedOf(balance, "AL").compareTo(new BigDecimal("6.00")));
    }

    @Test
    void snapshotCarryIsKeptWhileStillWithinPolicy() {
        int year = LocalDate.now().getYear();
        LocalDateTime importedAt = LocalDateTime.now().minusDays(1);
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(
                LeaveBalanceSnapshot.builder()
                        .userId(userId).year(year)
                        .usedDays(new BigDecimal("4.00"))
                        .carriedDays(new BigDecimal("2.00"))
                        .totalRemainingDays(new BigDecimal("10.00"))
                        .importedAt(importedAt).build()));
        LeaveCarryCalculator.Rule rule = new LeaveCarryCalculator.Rule("01-01", "12-31", 5, true);
        when(leaveCarryService.rule()).thenReturn(rule);
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(List.of());

        Map<String, Object> balance = service.balanceOf(userId);

        // Phần tồn nhập phải đi qua đúng quy định bảo lưu của ngày hiện tại — test so với
        // chính capCarry để không phụ thuộc test chạy vào tháng nào.
        LeaveCarryCalculator.CappedCarry capped = LeaveCarryCalculator.capCarry(
                rule, year, LocalDate.now(), new BigDecimal("2.00"),
                BigDecimal.ZERO, new BigDecimal("8.00"), BigDecimal.ZERO);
        assertBig(capped.remaining().toPlainString(), balance.get("carriedRemaining"));
        assertBig(capped.toExpire().toPlainString(), balance.get("expiredCarry"));
        assertBig("4.00", balance.get("annualUsed"));
        assertBig("8.00", balance.get("annualRemaining"));
        assertBig(capped.remaining().add(new BigDecimal("8.00")).toPlainString(),
                balance.get("remaining"));
    }

    /** Role MANAGER -> cộng phép chức vụ, bất kể tên chức danh. */
    @Test
    void managerRoleGetsPositionBonus() {
        when(ruleService.get("leave_position_bonus")).thenReturn(Map.of(
                "manager_bonus_days", 3, "position_bonus_days", 0));
        when(userRepository.findById(userId)).thenReturn(Optional.of(
                User.builder().positionName("Team Lead").role(Roles.MANAGER).build()));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("GRANT", new BigDecimal("12.00"), "AL", null)));

        Map<String, Object> balance = service.balanceOf(userId);

        assertBig("3.00", balance.get("positionBonus"));
        assertBig("9.00", balance.get("baseAnnual"));
    }

    /**
     * Nhân sự nghiệp vụ (role HR) mang chức danh "Trưởng phòng Nhân sự" nhưng KHÔNG phải
     * quản lý con người -> chỉ hưởng phép chức vụ chung, không hưởng phép quản lý.
     */
    @Test
    void hrStaffWithManagerTitleDoesNotGetPositionBonus() {
        when(ruleService.get("leave_position_bonus")).thenReturn(Map.of(
                "manager_bonus_days", 3, "position_bonus_days", 0));
        when(userRepository.findById(userId)).thenReturn(Optional.of(
                User.builder().positionName("Trưởng phòng Nhân sự").role(Roles.HR).build()));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                entry("GRANT", new BigDecimal("12.00"), "AL", null)));

        Map<String, Object> balance = service.balanceOf(userId);

        assertBig("0.00", balance.get("positionBonus"));
        assertBig("12.00", balance.get("baseAnnual"));
    }

    private void assertBig(String expected, Object actual) {
        assertEquals(0, ((BigDecimal) actual).compareTo(new BigDecimal(expected)));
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
