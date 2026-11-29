package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.entity.LeaveType;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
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
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kết chuyển năm sau phải đọc số dư đầu kỳ HR nhập từ CSV — nếu chỉ tính từ sổ cũ thì
 * phần phép còn lại sau migrate bị mất hoặc sai.
 */
@ExtendWith(MockitoExtension.class)
class LeaveCarryServiceTest {

    @Mock private LeaveLedgerRepository leaveLedgerRepository;
    @Mock private LeaveTypeRepository leaveTypeRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private RuleService ruleService;
    @Mock private LeaveBalanceSnapshotRepository snapshotRepository;

    private LeaveCarryService service;
    private final UUID userId = UUID.randomUUID();
    private final int completedYear = LocalDate.now().getYear() - 1;

    @BeforeEach
    void setUp() {
        service = new LeaveCarryService(leaveLedgerRepository, leaveTypeRepository, userRepository,
                auditLogRepository, ruleService, snapshotRepository);
        when(ruleService.get("leave_carryover")).thenReturn(Map.of(
                "keep_all_until", "04-01", "expire_from", "07-01",
                "max_keep_days", 5, "prioritize_carryover", true));
        when(leaveTypeRepository.findAll()).thenReturn(List.of(
                LeaveType.builder().code("AL").name("Phép năm").deductsAnnualLeave(true).build()));
    }

    @Test
    void rolloverUsesImportedBaselinePlusLaterEntries() {
        User user = activeUser();
        LocalDateTime importedAt = LocalDateTime.of(completedYear, 10, 1, 9, 0);
        when(userRepository.findAll()).thenReturn(List.of(user));
        when(snapshotRepository.findByUserIdAndYear(user.getId(), completedYear))
                .thenReturn(Optional.of(snapshot(importedAt)));
        when(snapshotRepository.findByUserIdAndYear(user.getId(), LocalDate.now().getYear()))
                .thenReturn(Optional.empty());

        LeaveLedgerEntry beforeImport = entry("USED", "20", LocalDate.of(completedYear, 3, 1));
        beforeImport.setCreatedAt(importedAt.minusDays(30));
        LeaveLedgerEntry usedAfter = entry("USED", "2", LocalDate.of(completedYear, 11, 10));
        usedAfter.setCreatedAt(importedAt.plusDays(40));
        LeaveLedgerEntry adjustAfter = entry("ADJUST", "1", LocalDate.of(completedYear, 11, 20));
        adjustAfter.setCreatedAt(importedAt.plusDays(50));
        // Dòng tồn cũ không phải quỹ năm, không được kết chuyển lần nữa.
        LeaveLedgerEntry carryGrant = entry("GRANT", "4", LocalDate.of(completedYear, 1, 2));
        carryGrant.setReason("Bảo lưu phép năm " + (completedYear - 1));
        carryGrant.setCreatedAt(importedAt.minusDays(200));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId()))
                .thenReturn(List.of(adjustAfter, usedAfter, carryGrant, beforeImport));

        Map<String, Object> result = service.rollover(completedYear, true);

        // Quỹ năm đầu kỳ = 8 − 3 (tồn) = 5; sau nhập: −2 ngày nghỉ +1 điều chỉnh = 4.
        assertEquals(1, result.get("grantedUsers"));
        assertDays("4", (BigDecimal) result.get("totalDays"));
    }

    @Test
    void rolloverFallsBackToLedgerWhenNoSnapshot() {
        User user = activeUser();
        when(userRepository.findAll()).thenReturn(List.of(user));
        when(snapshotRepository.findByUserIdAndYear(user.getId(), completedYear))
                .thenReturn(Optional.empty());
        when(snapshotRepository.findByUserIdAndYear(user.getId(), LocalDate.now().getYear()))
                .thenReturn(Optional.empty());
        LeaveLedgerEntry grant = entry("GRANT", "12", LocalDate.of(completedYear, 1, 2));
        grant.setReason("Cấp phép năm " + completedYear);
        LeaveLedgerEntry used = entry("USED", "5", LocalDate.of(completedYear, 7, 1));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(user.getId()))
                .thenReturn(List.of(used, grant));

        Map<String, Object> result = service.rollover(completedYear, true);

        assertDays("7", (BigDecimal) result.get("totalDays"));
    }

    @Test
    void cappedCarryOfReadsImportedBaseline() {
        int year = LocalDate.now().getYear();
        LocalDate today = LocalDate.of(year, 5, 15);
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(
                currentYearSnapshot(year, new BigDecimal("2"), new BigDecimal("9"), today)));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of());

        LeaveCarryCalculator.CappedCarry capped = service.cappedCarryOf(userId, today);

        assertNotNull(capped);
        // Tồn còn nguyên trước mốc cắt; 2 ngày chưa vượt mức giữ tối đa 5 nên chưa cắt.
        assertDays("2", capped.available());
        assertDays("2", capped.remaining());
        assertDays("0", capped.toExpire());
    }

    @Test
    void applyExpiryCutsImportedCarryAndWritesExpiredEntry() {
        int year = LocalDate.now().getYear();
        LocalDate today = LocalDate.of(year, 7, 5); // sau 07-01: cắt toàn bộ tồn
        when(userRepository.findAll()).thenReturn(List.of(activeUser()));
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(
                currentYearSnapshot(year, new BigDecimal("2"), new BigDecimal("9"), today)));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of());

        assertEquals(1, service.applyExpiry(today));

        org.mockito.ArgumentCaptor<LeaveLedgerEntry> captor =
                org.mockito.ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(leaveLedgerRepository).save(captor.capture());
        LeaveLedgerEntry written = captor.getValue();
        assertEquals("EXPIRED", written.getAction());
        assertDays("-2", written.getAmount());
        assertEquals(true, written.getReason().contains("(năm " + year + ")"));
    }

    @Test
    void cappedCarryOfDoesNotReCutCarryAlreadyExpiredAtEarlierCut() {
        int year = LocalDate.now().getYear();
        LocalDate today = LocalDate.of(year, 8, 1); // sau mốc 07-01
        LeaveBalanceSnapshot snap = currentYearSnapshot(year, new BigDecimal("8"), new BigDecimal("20"),
                LocalDate.of(year, 3, 1));
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(snap));
        LocalDateTime importedAt = snap.getImportedAt();
        // Mốc 01/04 cắt 5 ngày, mốc 01/07 cắt nốt 3 — cộng lại đúng 8 ngày tồn.
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                expiredEntry("3", year, "07-01", importedAt.plusDays(122)),
                expiredEntry("5", year, "04-01", importedAt.plusDays(31))));

        LeaveCarryCalculator.CappedCarry capped = service.cappedCarryOf(userId, today);

        assertNotNull(capped);
        // Cắt lại cả 8 ngày ở mốc 07/01 là trừ hai lần: quỹ và sổ sẽ âm 8 ngày.
        assertDays("0", capped.toExpire());
        assertDays("0", capped.available());
    }

    @Test
    void applyExpiryWritesOnlyRemainingCarryAfterEarlierCut() {
        int year = LocalDate.now().getYear();
        LocalDate today = LocalDate.of(year, 7, 5);
        when(userRepository.findAll()).thenReturn(List.of(activeUser()));
        LeaveBalanceSnapshot snap = currentYearSnapshot(year, new BigDecimal("8"), new BigDecimal("20"),
                LocalDate.of(year, 3, 1));
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(snap));
        LocalDateTime importedAt = snap.getImportedAt();
        // Đã cắt 5 ngày từ mốc 01/04; mốc 07/01 chỉ còn phải cắt 3.
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId)).thenReturn(List.of(
                expiredEntry("5", year, "04-01", importedAt.plusDays(31))));

        service.applyExpiry(today);

        org.mockito.ArgumentCaptor<LeaveLedgerEntry> captor =
                org.mockito.ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(leaveLedgerRepository).save(captor.capture());
        assertDays("-3", captor.getValue().getAmount());
    }

    @Test
    void movementAnchorUsesCutoffDateNotImportTime() {
        int year = LocalDate.now().getYear();
        LocalDate today = LocalDate.of(year, 5, 15);
        LocalDate cutoff = LocalDate.of(year, 3, 31);
        LeaveBalanceSnapshot snap = LeaveBalanceSnapshot.builder()
                .userId(userId).year(year)
                .usedDays(new BigDecimal("4")).carriedDays(new BigDecimal("2"))
                .totalRemainingDays(new BigDecimal("9"))
                .cutoffDate(cutoff)
                .importedAt(cutoff.plusDays(60).atStartOfDay()) // file chốt sớm, HR nhập muộn
                .build();
        when(snapshotRepository.findByUserIdAndYear(userId, year)).thenReturn(Optional.of(snap));
        // Nghỉ ngày 05/04: sau ngày chốt nhưng trước lúc nhập → vẫn phải trừ vào tồn.
        LeaveLedgerEntry usedAfterCutoff = entry("USED", "1", LocalDate.of(year, 4, 5));
        usedAfterCutoff.setCreatedAt(cutoff.plusDays(6).atStartOfDay());
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(List.of(usedAfterCutoff));

        LeaveCarryCalculator.CappedCarry capped = service.cappedCarryOf(userId, today);

        assertNotNull(capped);
        assertDays("1", capped.usedFromCarry());
    }

    @Test
    void rolloverSkipsUsersWhoseNewYearWasAlreadyImported() {
        User user = activeUser();
        when(userRepository.findAll()).thenReturn(List.of(user));
        // HR đã nhập số dư cho năm mới (file đã gồm phép tồn) → cộng thêm là trùng ngày.
        when(snapshotRepository.findByUserIdAndYear(user.getId(), LocalDate.now().getYear()))
                .thenReturn(Optional.of(LeaveBalanceSnapshot.builder()
                        .userId(userId).year(LocalDate.now().getYear()).build()));

        Map<String, Object> result = service.rollover(completedYear, true);

        assertEquals(0, result.get("grantedUsers"));
        assertEquals(1, result.get("skippedUsers"));
    }

    private LeaveLedgerEntry expiredEntry(String amount, int year, String policyMd, LocalDateTime createdAt) {
        LeaveLedgerEntry e = entry("EXPIRED", "-" + amount, LocalDate.of(year, 7, 1));
        e.setReason("Cắt toàn bộ phép tồn còn lại từ " + policyMd + " (năm " + year + ")");
        e.setCreatedAt(createdAt);
        return e;
    }

    private LeaveBalanceSnapshot currentYearSnapshot(int year, BigDecimal carried, BigDecimal total,
                                                     LocalDate importedOn) {
        return LeaveBalanceSnapshot.builder()
                .userId(userId).year(year)
                .usedDays(new BigDecimal("4"))
                .carriedDays(carried)
                .totalRemainingDays(total)
                .importedAt(importedOn.minusDays(10).atStartOfDay()).build();
    }

    private User activeUser() {
        User user = User.builder().employeeCode("A1").fullName("Nguyễn Văn A")
                .status("ACTIVE").build();
        user.setId(userId);
        return user;
    }

    private LeaveBalanceSnapshot snapshot(LocalDateTime importedAt) {
        // used=6 (đã nằm trong số nhập), tồn=3, tổng còn 8 → quỹ năm còn 5.
        return LeaveBalanceSnapshot.builder()
                .userId(userId).year(completedYear)
                .usedDays(new BigDecimal("6"))
                .carriedDays(new BigDecimal("3"))
                .totalRemainingDays(new BigDecimal("8"))
                .importedAt(importedAt).build();
    }

    private LeaveLedgerEntry entry(String action, String amount, LocalDate effectiveDate) {
        return LeaveLedgerEntry.builder()
                .userId(userId).leaveType("AL").action(action)
                .amount(new BigDecimal(amount)).effectiveDate(effectiveDate)
                .reason("test").build();
    }

    private void assertDays(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)),
                "expected " + expected + " but was " + actual);
    }
}
