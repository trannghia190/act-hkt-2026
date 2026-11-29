package com.act.pulse.modules.attendance.service;

import com.act.pulse.modules.attendance.dto.response.LeaveBalanceImportResultDto;
import com.act.pulse.modules.attendance.entity.LeaveBalanceSnapshot;
import com.act.pulse.modules.attendance.entity.LeaveLedgerEntry;
import com.act.pulse.modules.attendance.repository.AuditLogRepository;
import com.act.pulse.modules.attendance.repository.LeaveBalanceSnapshotRepository;
import com.act.pulse.modules.attendance.repository.LeaveLedgerRepository;
import com.act.pulse.modules.attendance.repository.TeamRepository;
import com.act.pulse.modules.auth.entity.User;
import com.act.pulse.modules.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveBalanceImportServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private LeaveBalanceSnapshotRepository snapshotRepository;
    @Mock private LeaveBalanceService leaveBalanceService;
    @Mock private LeaveCarryService leaveCarryService;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private LeaveLedgerRepository leaveLedgerRepository;

    /** Mốc hết hạn ngoài năm, hạn mức đủ rộng: tồn nhập không bị cảnh báo. */
    private static final LeaveCarryCalculator.Rule OPEN_POLICY =
            new LeaveCarryCalculator.Rule("01-01", "13-01", 5, true);

    private LeaveBalanceImportService service;

    private static final String HEADER =
            "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,Phép đã sử dụng\n";

    @BeforeEach
    void setUp() {
        service = new LeaveBalanceImportService(userRepository, snapshotRepository,
                leaveBalanceService, leaveCarryService, auditLogRepository, teamRepository,
                leaveLedgerRepository);
    }

    @Test
    void previewMapsTargetsAndWarnsNameMismatchWithoutWriting() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn Mới").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        when(leaveBalanceService.balanceOf(any())).thenReturn(Map.of(
                "annualUsed", new BigDecimal("2"),
                "carriedRemaining", new BigDecimal("1"),
                "remaining", new BigDecimal("9")));
        when(leaveCarryService.rule()).thenReturn(OPEN_POLICY);

        LeaveBalanceImportResultDto result = service.preview(file(HEADER + "A1,Tên Cũ,10,2,3\n"));

        assertFalse(result.applied());
        assertEquals(1, result.successCount());
        assertEquals(0, result.errorCount());
        LeaveBalanceImportResultDto.RowResult row = result.rows().get(0);
        assertDecimal("10", row.targetRemaining());
        assertDecimal("2", row.targetCarried());
        assertDecimal("8", row.targetAnnualRemaining());
        assertDecimal("2", row.currentUsed());
        assertFalse(row.nameMatches());
        assertEquals(1, row.warnings().size());
        verify(snapshotRepository, never()).save(any());
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    void reportsUnknownDuplicateAndInvalidRows() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        when(userRepository.findByEmployeeCodeIgnoreCase("MISSING")).thenReturn(Optional.empty());

        LeaveBalanceImportResultDto result = service.preview(file(HEADER
                + "MISSING,X,5,0,0\n"
                + "A1,A,2,3,0\n"
                + "A1,A,5,0,0\n"));

        assertEquals(0, result.successCount());
        assertEquals(3, result.errorCount());
        assertTrue(result.errors().get(0).message().contains("Không tìm thấy"));
        assertTrue(result.errors().get(1).message().contains("lớn hơn"));
        // Thông báo phải nêu cả hai giá trị để HR sửa được ngay trong file.
        assertTrue(result.errors().get(1).message().contains("(3)"), result.errors().get(1).message());
        assertTrue(result.errors().get(1).message().contains("(2)"), result.errors().get(1).message());
        assertTrue(result.errors().get(2).message().contains("trùng"));
    }

    @Test
    void reportsOffendingValueForInvalidNumbers() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));

        LeaveBalanceImportResultDto result = service.preview(file(HEADER + "A1,A,-1,0,0\n"));

        assertEquals(1, result.errorCount());
        String message = result.errors().get(0).message();
        assertTrue(message.contains("âm"), message);
        assertTrue(message.contains("-1"), message);
        assertEquals(2, result.errors().get(0).rowNumber()); // header = dòng 1, dữ liệu đầu = dòng 2
    }

    @Test
    void applyUpsertsSnapshotAndWritesAudit() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        when(leaveBalanceService.balanceOf(any())).thenReturn(Map.of(
                "annualUsed", new BigDecimal("1"),
                "carriedRemaining", new BigDecimal("0"),
                "remaining", new BigDecimal("5")));
        when(snapshotRepository.findByUserIdAndYear(any(), any())).thenReturn(Optional.empty());
        when(leaveCarryService.rule()).thenReturn(OPEN_POLICY);

        LeaveBalanceImportResultDto result = service.apply(file(HEADER + "A1,A,10,2,3\n"));

        assertTrue(result.applied());
        assertEquals(1, result.successCount());
        verify(snapshotRepository).save(any(LeaveBalanceSnapshot.class));
        verify(auditLogRepository).save(any());
    }

    @Test
    void applyRecordsCutoffDateAndWritesOpeningLedgerEntry() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        when(leaveBalanceService.balanceOf(any())).thenReturn(Map.of(
                "annualUsed", new BigDecimal("0"),
                "carriedRemaining", new BigDecimal("0"),
                "remaining", new BigDecimal("0")));
        when(snapshotRepository.findByUserIdAndYear(any(), any())).thenReturn(Optional.empty());
        when(leaveCarryService.rule()).thenReturn(OPEN_POLICY);
        String header = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,"
                + "Phép đã sử dụng,Ngày chốt số dư\n";

        service.apply(file(header + "A1,A,10,2,3,31/03/2026\n"));

        org.mockito.ArgumentCaptor<LeaveBalanceSnapshot> snapshotCaptor =
                org.mockito.ArgumentCaptor.forClass(LeaveBalanceSnapshot.class);
        verify(snapshotRepository).save(snapshotCaptor.capture());
        assertEquals(java.time.LocalDate.of(2026, 3, 31), snapshotCaptor.getValue().getCutoffDate());

        // Sổ phép phải có dòng mốc để nhân viên thấy số dư được chốt lại, không chỉ audit log.
        org.mockito.ArgumentCaptor<LeaveLedgerEntry> ledgerCaptor =
                org.mockito.ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(leaveLedgerRepository).save(ledgerCaptor.capture());
        LeaveLedgerEntry opening = ledgerCaptor.getValue();
        assertEquals("OPENING", opening.getAction());
        assertDecimal("10", opening.getAmount());
        assertEquals(java.time.LocalDate.of(2026, 3, 31), opening.getEffectiveDate());
    }

    @Test
    void reimportInSameYearRefreshesOpeningEntryInsteadOfAddingOne() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        when(leaveBalanceService.balanceOf(any())).thenReturn(Map.of(
                "annualUsed", new BigDecimal("0"),
                "carriedRemaining", new BigDecimal("0"),
                "remaining", new BigDecimal("0")));
        when(snapshotRepository.findByUserIdAndYear(any(), any())).thenReturn(Optional.empty());
        when(leaveCarryService.rule()).thenReturn(OPEN_POLICY);
        java.time.LocalDate cutoff = java.time.LocalDate.now().minusDays(1);
        LeaveLedgerEntry opening = LeaveLedgerEntry.builder()
                .userId(user.getId()).leaveType("AL").action("OPENING")
                .amount(new BigDecimal("4")).balanceAfter(new BigDecimal("4"))
                .reason("Số dư đầu kỳ năm " + cutoff.getYear())
                .effectiveDate(java.time.LocalDate.of(cutoff.getYear(), 1, 2)).build();
        // Dòng mốc cũ tạo từ lần nhập trước — phải được cập nhật, không sinh thêm dòng mới.
        opening.setCreatedAt(java.time.LocalDateTime.now().minusMonths(1));
        when(leaveLedgerRepository.findByUserIdOrderByCreatedAtDesc(any()))
                .thenReturn(java.util.List.of(opening));
        String header = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,"
                + "Phép đã sử dụng,Ngày chốt số dư\n";
        String cutoffText = cutoff.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        service.apply(file(header + "A1,A,10,2,3," + cutoffText + "\n"));

        org.mockito.ArgumentCaptor<LeaveLedgerEntry> captor =
                org.mockito.ArgumentCaptor.forClass(LeaveLedgerEntry.class);
        verify(leaveLedgerRepository).save(captor.capture());
        assertEquals(opening, captor.getValue());
        assertDecimal("10", opening.getAmount());
        assertEquals(cutoff, opening.getEffectiveDate());
        // Mốc mở sổ phải trùng lúc nhập mới để cột "Số dư sau" cộng dồn từ đúng số mở.
        assertTrue(opening.getCreatedAt().isAfter(java.time.LocalDateTime.now().minusMinutes(5)));
    }

    @Test
    void rejectsCutoffDateInTheFuture() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        String header = "Mã NV,Tên NV,Phép còn lại có thể sử dụng,Phép tồn năm cũ,"
                + "Phép đã sử dụng,Ngày chốt số dư\n";
        String future = java.time.LocalDate.now().plusDays(30)
                .format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        LeaveBalanceImportResultDto result = service.preview(file(header + "A1,A,10,2,3," + future + "\n"));

        assertEquals(1, result.errorCount());
        assertTrue(result.errors().get(0).message().contains("tương lai"));
    }

    @Test
    void previewWarnsWhenCarriedDaysAlreadyExpiredByPolicy() {
        User user = User.builder()
                .employeeCode("A1").fullName("Nguyễn Văn A").status("ACTIVE").build();
        when(userRepository.findByEmployeeCodeIgnoreCase("A1")).thenReturn(Optional.of(user));
        when(leaveBalanceService.balanceOf(any())).thenReturn(Map.of(
                "annualUsed", new BigDecimal("0"),
                "carriedRemaining", new BigDecimal("0"),
                "remaining", new BigDecimal("0")));
        // Mốc hết hạn rơi vào đầu năm nên cảnh báo xuất hiện bất kể ngày chạy test.
        when(leaveCarryService.rule()).thenReturn(
                new LeaveCarryCalculator.Rule("01-01", "01-01", 0, true));

        LeaveBalanceImportResultDto result = service.preview(file(HEADER + "A1,A,10,2,0\n"));

        assertEquals(1, result.successCount());
        String warnings = String.join(" | ", result.rows().get(0).warnings());
        assertTrue(warnings.contains("quá hạn"), warnings);
        // Dòng vẫn hợp lệ và vẫn được ghi — quy định chỉ được áp khi tính số dư.
        verify(snapshotRepository, never()).save(any());
    }

    private MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "balances.csv", "text/csv",
                content.getBytes(StandardCharsets.UTF_8));
    }

    private void assertDecimal(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)),
                "expected " + expected + " but was " + actual);
    }
}
